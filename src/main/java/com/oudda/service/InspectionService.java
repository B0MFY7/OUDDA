package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.AssetInspection;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetInspectionRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * الفحص والتقييم — §3.12 (FR-125…FR-133)، الدفعة 2.
 *
 * <p>التدفق: إنشاء سجل فحص مرتبط بأصل (FR-125) بنوعه (FR-126: قبل
 * التسليم / عند الإرجاع / دوري / بعد الصيانة / بسبب بلاغ عطل) ونتيجته
 * (FR-130) وحالته المادية (FR-127) وملاحظاته (FR-128) — كمسودة قابلة
 * للتعديل ← تقديم (يُقفل التعديل) ← مراجعة (FR-133: تربط النتيجة
 * بإجراء — وتُحدَّث حالة الأصل تبعاً للنتيجة).
 *
 * <p>أثر المراجعة على حالة الأصل (موثق — لأن SRS لا يفصّل جدول انتقال
 * الفحص): سليم/سليم مع ملاحظات وأصل تحت الصيانة ← متاح؛ غير صالح ←
 * تالف (والحالة الشرطية تالفة)؛ يحتاج صيانة وأصل متاح ← تحت الصيانة
 * (ويُعرض زر «إنشاء بلاغ صيانة» من صفحة الفحص)؛ يحتاج فحصاً إضافياً ←
 * بلا تغيير؛ وأصل مستعار لا تُغيَّر حالته بالفحص (يبقى مستعاراً حتى
 * إرجاعه — حالته تُحسم عند الإرجاع FR-121).
 *
 * <p>إرفاق الصور والملفات بنتائج الفحص (FR-129) من الدفعة 3
 * (المرفقات) — لا زر رفع هنا حتى تُبنى.
 */
@Service
@Transactional
public class InspectionService {

    /** الحالات المادية المسموح تسجيلها (FR-127) — تُخزَّن نصاً في condition_status. */
    public static final List<String> CONDITION_STATUSES = List.of(
            "EXCELLENT", "GOOD", "FAIR", "POOR", "DAMAGED");

    private final AssetInspectionRepository inspections;
    private final AssetRepository assets;
    private final BorrowingRecordRepository records;
    private final MaintenanceRequestRepository maintenance;
    private final UserRepository users;
    private final HistoryService history;
    private final AuditService audit;

    public InspectionService(AssetInspectionRepository inspections,
                             AssetRepository assets,
                             BorrowingRecordRepository records,
                             MaintenanceRequestRepository maintenance,
                             UserRepository users,
                             HistoryService history,
                             AuditService audit) {
        this.inspections = inspections;
        this.assets = assets;
        this.records = records;
        this.maintenance = maintenance;
        this.users = users;
        this.history = history;
        this.audit = audit;
    }

    public User loadUser(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        user.getRoles().size();
        user.getRoles().forEach(r -> r.getPermissions().size());
        return user;
    }

    // ---------- القوائم والعرض (FR-132) ----------

    /** قائمة الفحوصات: المراجِع والمدقق يريان الكل؛ وغيرهما فحوصاته فقط. */
    @Transactional(readOnly = true)
    public List<AssetInspection> listInspections(User actor) {
        List<AssetInspection> list;
        if (actor.hasPermission("INSPECTION_REVIEW") || actor.hasPermission("AUDITLOGVIEW")) {
            list = inspections.findAll(org.springframework.data.domain.Sort.by(
                    org.springframework.data.domain.Sort.Direction.DESC, "inspectedAt"));
        } else {
            list = inspections.findByInspectedByIdOrderByInspectedAtDesc(actor.getId());
        }
        list.forEach(this::initialize);
        return list;
    }

    @Transactional(readOnly = true)
    public AssetInspection getInspection(Long id) {
        AssetInspection inspection = inspections.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("سجل الفحص غير موجود"));
        initialize(inspection);
        return inspection;
    }

    /** عرض فحص: فاحصه، أو المراجِع، أو المدقق — لا غيرهم. */
    public void requireCanViewInspection(User actor, AssetInspection inspection) {
        boolean allowed = (inspection.getInspectedBy() != null
                && inspection.getInspectedBy().getId().equals(actor.getId()))
                || actor.hasPermission("INSPECTION_REVIEW")
                || actor.hasPermission("AUDITLOGVIEW");
        if (!allowed) {
            throw new IllegalStateException("لا يحق لك عرض هذا الفحص — لست فاحصه ولا مراجِعاً");
        }
    }

    @Transactional(readOnly = true)
    public List<AssetInspection> inspectionsForAsset(Long assetId) {
        List<AssetInspection> list = inspections.findByAssetIdOrderByInspectedAtDesc(assetId);
        list.forEach(this::initialize);
        return list;
    }

    /** فحوصات طلب صيانة — تُعرض في صفحة البلاغ (FR-132/153). */
    @Transactional(readOnly = true)
    public List<AssetInspection> inspectionsForMaintenanceRequest(Long maintenanceRequestId) {
        List<AssetInspection> list =
                inspections.findByMaintenanceRequestIdOrderByInspectedAtDesc(maintenanceRequestId);
        list.forEach(this::initialize);
        return list;
    }

    // ---------- إنشاء الفحص (FR-125…FR-131) ----------

    public AssetInspection create(String actorEmail, Long assetId,
                                  AssetInspection.InspectionType type,
                                  String conditionStatus,
                                  AssetInspection.InspectionResult result,
                                  String notes,
                                  Long borrowingRecordId, Long maintenanceRequestId) {
        User actor = loadUser(actorEmail);
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        if (type == null) {
            throw new IllegalArgumentException("نوع الفحص إلزامي (FR-126)");
        }
        if (conditionStatus == null || !CONDITION_STATUSES.contains(conditionStatus)) {
            throw new IllegalArgumentException("الحالة المادية غير صحيحة — اختر من القيم المعتمدة (FR-127)");
        }
        if (result == null) {
            throw new IllegalArgumentException("نتيجة الفحص إلزامية (FR-130)");
        }
        AssetInspection inspection = new AssetInspection();
        inspection.setAsset(asset);
        inspection.setInspectedBy(actor);
        inspection.setInspectionType(type);
        inspection.setConditionStatus(conditionStatus);
        inspection.setResult(result);
        inspection.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        inspection.setStatus(AssetInspection.InspectionStatus.DRAFT);
        inspection.setInspectedAt(LocalDateTime.now());
        if (borrowingRecordId != null) {
            BorrowingRecord record = records.findById(borrowingRecordId)
                    .orElseThrow(() -> new IllegalArgumentException("سجل الإعارة غير موجود"));
            if (!record.getAsset().getId().equals(asset.getId())) {
                throw new IllegalArgumentException("سجل الإعارة لا يخص هذا الأصل");
            }
            inspection.setBorrowingRecord(record);
        }
        if (maintenanceRequestId != null) {
            MaintenanceRequest request = maintenance.findById(maintenanceRequestId)
                    .orElseThrow(() -> new IllegalArgumentException("طلب الصيانة غير موجود"));
            if (!request.getAsset().getId().equals(asset.getId())) {
                throw new IllegalArgumentException("طلب الصيانة لا يخص هذا الأصل");
            }
            inspection.setMaintenanceRequest(request);
        }
        AssetInspection saved = inspections.save(inspection);
        history.record(asset, actor, "INSPECTION_CREATED",
                "فحص جديد (" + saved.getTypeLabel() + ") بواسطة " + actor.getName()
                        + " — النتيجة: " + saved.getResultLabel()
                        + "، الحالة المادية: " + conditionStatus,
                "ASSET_INSPECTION", saved.getId());
        audit.log(actor, "INSPECTION_CREATE", "AssetInspection", saved.getId(),
                "إنشاء فحص على أصل " + asset.getAssetTag() + " — " + saved.getResultLabel());
        return saved;
    }

    /** تعديل فحص: مسودة فقط؛ فاحصه أو حامل INSPECTION_UPDATE. */
    public AssetInspection update(String actorEmail, Long inspectionId,
                                  AssetInspection.InspectionType type,
                                  String conditionStatus,
                                  AssetInspection.InspectionResult result,
                                  String notes) {
        User actor = loadUser(actorEmail);
        AssetInspection inspection = getInspection(inspectionId);
        if (inspection.getStatus() != AssetInspection.InspectionStatus.DRAFT) {
            throw new IllegalStateException("لا يمكن تعديل الفحص بعد تقديمه — حالته: " + inspection.getStatusLabel());
        }
        if ((inspection.getInspectedBy() == null
                || !inspection.getInspectedBy().getId().equals(actor.getId()))
                && !actor.hasPermission("INSPECTION_UPDATE")) {
            throw new IllegalStateException("لا يحق لك تعديل هذا الفحص — لست فاحصه");
        }
        if (type == null) {
            throw new IllegalArgumentException("نوع الفحص إلزامي (FR-126)");
        }
        if (conditionStatus == null || !CONDITION_STATUSES.contains(conditionStatus)) {
            throw new IllegalArgumentException("الحالة المادية غير صحيحة (FR-127)");
        }
        if (result == null) {
            throw new IllegalArgumentException("نتيجة الفحص إلزامية (FR-130)");
        }
        inspection.setInspectionType(type);
        inspection.setConditionStatus(conditionStatus);
        inspection.setResult(result);
        inspection.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        AssetInspection saved = inspections.save(inspection);
        history.record(inspection.getAsset(), actor, "INSPECTION_UPDATED",
                "تعديل سجل الفحص بواسطة " + actor.getName(),
                "ASSET_INSPECTION", saved.getId());
        audit.log(actor, "INSPECTION_UPDATE", "AssetInspection", saved.getId(),
                "تعديل فحص على أصل " + inspection.getAsset().getAssetTag());
        return saved;
    }

    /** تقديم الفحص: مسودة ← مقدَّم (يُقفل التعديل تمهيداً للمراجعة). */
    public AssetInspection submit(String actorEmail, Long inspectionId) {
        User actor = loadUser(actorEmail);
        AssetInspection inspection = getInspection(inspectionId);
        if (inspection.getStatus() != AssetInspection.InspectionStatus.DRAFT) {
            throw new IllegalStateException("الفحص ليس مسودة — حالته: " + inspection.getStatusLabel());
        }
        if ((inspection.getInspectedBy() == null
                || !inspection.getInspectedBy().getId().equals(actor.getId()))
                && !actor.hasPermission("INSPECTION_SUBMIT")) {
            throw new IllegalStateException("لا يحق لك تقديم هذا الفحص — لست فاحصه");
        }
        inspection.setStatus(AssetInspection.InspectionStatus.SUBMITTED);
        AssetInspection saved = inspections.save(inspection);
        history.record(inspection.getAsset(), actor, "INSPECTION_SUBMITTED",
                "تقديم الفحص للمراجعة بواسطة " + actor.getName(),
                "ASSET_INSPECTION", saved.getId());
        audit.log(actor, "INSPECTION_SUBMIT", "AssetInspection", saved.getId(),
                "تقديم فحص على أصل " + inspection.getAsset().getAssetTag());
        return saved;
    }

    /** مراجعة الفحص (FR-133): مقدَّم ← مراجَع، وتُحدَّث حالة الأصل تبعاً للنتيجة. */
    public AssetInspection review(String actorEmail, Long inspectionId, String reviewNotes) {
        User actor = loadUser(actorEmail);
        AssetInspection inspection = getInspection(inspectionId);
        if (inspection.getStatus() != AssetInspection.InspectionStatus.SUBMITTED) {
            throw new IllegalStateException("المراجعة بعد التقديم فقط — حالة الفحص: " + inspection.getStatusLabel());
        }
        inspection.setStatus(AssetInspection.InspectionStatus.REVIEWED);
        inspection.setReviewedBy(actor);
        inspection.setReviewedAt(LocalDateTime.now());
        inspection.setReviewNotes(reviewNotes == null || reviewNotes.isBlank()
                ? null : reviewNotes.trim());
        if (inspection.getResult() == null) {
            throw new IllegalStateException("لا يمكن مراجعة فحص بلا نتيجة — سجّله أولاً");
        }
        AssetInspection saved = inspections.save(inspection);
        Asset asset = inspection.getAsset();
        String effect;
        switch (inspection.getResult()) {
            case GOOD, GOOD_WITH_NOTES -> {
                if (asset.getStatus() == Asset.AssetStatus.MAINTENANCE) {
                    asset.setStatus(Asset.AssetStatus.AVAILABLE);
                    effect = "الأصل عاد متاحاً";
                } else {
                    effect = "بلا تغيير على حالة الأصل (" + asset.getStatus() + ")";
                }
            }
            case NOT_SUITABLE -> {
                asset.setStatus(Asset.AssetStatus.DAMAGED);
                asset.setConditionStatus(Asset.ConditionStatus.DAMAGED);
                effect = "الأصل صار تالفاً";
            }
            case NEEDS_MAINTENANCE -> {
                if (asset.getStatus() == Asset.AssetStatus.AVAILABLE) {
                    asset.setStatus(Asset.AssetStatus.MAINTENANCE);
                    effect = "الأصل صار تحت الصيانة — يلزم بلاغ صيانة";
                } else {
                    effect = "الأصل تحت الصيانة أصلاً — يلزم بلاغ صيانة";
                }
            }
            default -> effect = "بلا تغيير على حالة الأصل — يلزم فحص إضافي";
        }
        assets.save(asset);
        history.record(asset, actor, "INSPECTION_REVIEWED",
                "مراجعة الفحص من " + actor.getName() + " — النتيجة: " + saved.getResultLabel()
                        + " — " + effect,
                "ASSET_INSPECTION", saved.getId());
        audit.log(actor, "INSPECTION_REVIEW", "AssetInspection", saved.getId(),
                "مراجعة فحص على أصل " + asset.getAssetTag() + " — " + effect);
        return saved;
    }

    private void initialize(AssetInspection inspection) {
        inspection.getAsset().getAssetTag();
        inspection.getAsset().getName();
        if (inspection.getInspectedBy() != null) {
            inspection.getInspectedBy().getName();
        }
        if (inspection.getReviewedBy() != null) {
            inspection.getReviewedBy().getName();
        }
        if (inspection.getBorrowingRecord() != null) {
            inspection.getBorrowingRecord().getId();
        }
        if (inspection.getMaintenanceRequest() != null) {
            inspection.getMaintenanceRequest().getId();
        }
    }
}
