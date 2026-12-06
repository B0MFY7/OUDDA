package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.BorrowingExtension;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingExtensionRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.BorrowingRequestRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * تدفقات الاستعارة — §3.9–§3.11 (FR-086…FR-124)، الدفعة 2.
 *
 * <p>ملاحظتان عن الأرقام: نص SRS يقول FR-098 إلغاء الطلب وFR-100 تمديد
 * فترة الاستعارة — وPLAN.md وBATCH1-REPORT.md بدّلا الرقمين خطأً؛
 * المرجع هنا نص SRS نفسه (doc-90p.txt).
 *
 * <p>ما لم يكن موجوداً في Java قبل هذه الدفعة: لم يكن هناك أي متحكم
 * أو خدمة للإعارة إطلاقاً (الكيانات والمستودعات فقط) — فبُني التدفق
 * كاملاً (طلب ← اعتماد/رفض ← تسليم ← إرجاع) لأن التمديد والإلغاء
 * بلا طلب/إعارة قائمة لا شيء يمددانه أو يلغيانه؛ مرجع Laravel كان
 * يملك التدفق كاملاً، والبناء هنا مطابق له وظيفياً.
 *
 * <p>قواعد موثقة (كل رفض برسالة عربية واضحة):
 * <ul>
 *   <li>طلب جديد: الأصل متاح فقط (FR-089)؛ ولا طلب معتمد متعارض على
 *       الأصل نفسه (FR-090)؛ وموعد الإرجاع بعد تاريخ الاستلام، وتاريخ
 *       الاستلام ليس في الماضي.</li>
 *   <li>اعتماد: الطلب معلّق فقط، والأصل ما زال متاحاً (FR-095 + FR-229:
 *       منع اعتماد أصل غير متاح).</li>
 *   <li>رفض: سبب الرفض إلزامي (FR-096)؛ يُسجَّل المعتمِد ووقت القرار
 *       ونتيجته (FR-097).</li>
 *   <li>إلغاء (FR-098): الطلب معلّق أو معتمد فقط؛ صاحب الطلب نفسه أو
 *       حامل BORROWING_APPROVE.</li>
 *   <li>تعديل (FR-099): الطلب معلّق فقط؛ صاحبه أو حامل BORROWING_APPROVE.</li>
 *   <li>تسليم (FR-103…113): الطلب معتمد فقط؛ الأصل متاح؛ بلا إعارة نشطة
 *       على الأصل (FR-112)؛ ينشئ سجل إعارة مستقلاً (FR-111) ويحوّل
 *       الأصل إلى مستعار (FR-110).</li>
 *   <li>إرجاع (FR-114…124): إعارة نشطة فقط (FR-115)؛ نتيجة الإرجاع
 *       من قيم FR-120 الخمس؛ يُقارن الفعلي بالمتوقع ويُسجَّل التأخر
 *       (FR-117/118)؛ حالة الأصل بعد الإرجاع: سليم/ملاحظات/نقص ملحقات
 *       → متاح، تلف → تالف، يحتاج فحصاً → تحت الصيانة حتى يُفحص
 *       (FR-121 — لا يُعاد للخدمة قبل الفحص).</li>
 *   <li>تمديد (FR-100): طلب على إعارة نشطة فقط؛ موعد جديد بعد الموعد
 *       الحالي؛ طلب معلّق واحد فقط لكل إعارة؛ مقدِّمه المستعير نفسه
 *       أو حامل BORROWING_APPROVE؛ ويقرره حامل BORROWING_APPROVE
 *       (مع BORROWING_EXTEND) — وعند الموافقة يُحدَّث due_at.</li>
 * </ul>
 * كل خطوة تُسجَّل في سجل دورة حياة الأصل (FR-113/124/102) وفي سجل
 * التدقيق (§2.11/FR-182…193) — بلا استثناء.
 */
@Service
@Transactional
public class BorrowingService {

    /** موعد الإرجاع يُحسب حتى نهاية يومه (تاريخ الإرجاع المتوقع يوم كامل). */
    static LocalDateTime endOfDay(LocalDate date) {
        return date.atTime(23, 59);
    }

    /** نتائج الإرجاع الخمس (FR-120) — تُخزَّن رمزاً في return_condition. */
    public static final List<String> RETURN_CONDITIONS = List.of(
            "GOOD", "WITH_NOTES", "DAMAGED", "MISSING_ACCESSORIES", "NEEDS_INSPECTION");

    private final BorrowingRequestRepository requests;
    private final BorrowingRecordRepository records;
    private final BorrowingExtensionRepository extensions;
    private final AssetRepository assets;
    private final UserRepository users;
    private final HistoryService history;
    private final AuditService audit;
    private final NotificationService notifications;

    public BorrowingService(BorrowingRequestRepository requests,
                            BorrowingRecordRepository records,
                            BorrowingExtensionRepository extensions,
                            AssetRepository assets,
                            UserRepository users,
                            HistoryService history,
                            AuditService audit,
                            NotificationService notifications) {
        this.requests = requests;
        this.records = records;
        this.extensions = extensions;
        this.assets = assets;
        this.users = users;
        this.history = history;
        this.audit = audit;
        this.notifications = notifications;
    }

    public User loadUser(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        user.getRoles().size();
        user.getRoles().forEach(r -> r.getPermissions().size());
        return user;
    }

    // ---------- القوائم والعرض (FR-092/101/102) ----------

    /** قائمة الطلبات حسب النطاق: المعتمِد والمسؤول عن التسليم يريان الكل، وغيرهما طلباته فقط. */
    @Transactional(readOnly = true)
    public List<BorrowingRequest> listRequests(User actor, BorrowingRequest.RequestStatus filter) {
        boolean seesAll = actor.hasPermission("BORROWING_APPROVE")
                || actor.hasPermission("BORROWING_ISSUE");
        List<BorrowingRequest> list;
        if (seesAll) {
            list = filter == null
                    ? requests.findAll(org.springframework.data.domain.Sort.by(
                            org.springframework.data.domain.Sort.Direction.DESC, "createdAt"))
                    : requests.findByStatusOrderByCreatedAtDesc(filter);
        } else {
            list = requests.findByRequesterOrderByCreatedAtDesc(actor);
            if (filter != null) {
                list = list.stream().filter(r -> r.getStatus() == filter).toList();
            }
        }
        list.forEach(this::initializeRequest);
        return list;
    }

    @Transactional(readOnly = true)
    public BorrowingRequest getRequest(Long id) {
        BorrowingRequest request = requests.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("طلب الاستعارة غير موجود"));
        initializeRequest(request);
        return request;
    }

    /** سجل الإعارة الناتج عن طلب (إن وُجد) — للعرض في صفحة الطلب (FR-102). */
    @Transactional(readOnly = true)
    public BorrowingRecord recordForRequest(BorrowingRequest request) {
        return records.findByRequest(request).map(record -> {
            initializeRecord(record);
            return record;
        }).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<BorrowingExtension> extensionsForRecord(BorrowingRecord record) {
        List<BorrowingExtension> list = extensions.findByBorrowingRecordOrderByCreatedAtDesc(record);
        list.forEach(e -> {
            if (e.getRequestedBy() != null) {
                e.getRequestedBy().getName();
            }
            if (e.getDecidedBy() != null) {
                e.getDecidedBy().getName();
            }
        });
        return list;
    }

    /** عرض طلب: صاحبه، أو المعتمِد، أو مسؤول التسليم/الاستلام — لا غيرهم (FR-092). */
    public void requireCanViewRequest(User actor, BorrowingRequest request) {
        boolean allowed = request.getRequester().getId().equals(actor.getId())
                || actor.hasPermission("BORROWING_APPROVE")
                || actor.hasPermission("BORROWING_ISSUE")
                || actor.hasPermission("BORROWING_RETURN");
        if (!allowed) {
            throw new IllegalStateException("لا يحق لك عرض هذا الطلب — ليس طلبك ولا تملك صلاحية مراجعته أو تسليمه");
        }
    }

    // ---------- إنشاء الطلب (FR-086…FR-091) ----------

    public BorrowingRequest createRequest(String actorEmail, Long assetId,
                                          LocalDate startDate, LocalDate dueDate,
                                          String purpose, String notes) {
        User actor = loadUser(actorEmail);
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        validateDates(startDate, dueDate);
        if (asset.getStatus() != Asset.AssetStatus.AVAILABLE) {
            throw new IllegalStateException("الأصل غير متاح للاستعارة — حالته الحالية: " + asset.getStatus());
        }
        if (hasUnissuedApprovedRequest(asset)) {
            throw new IllegalStateException("يوجد طلب معتمد على هذا الأصل لم يُسلَّم بعد — لا طلبات متعارضة (FR-090)");
        }
        if (purpose == null || purpose.isBlank()) {
            throw new IllegalArgumentException("الغرض من الاستعارة إلزامي (FR-088)");
        }
        BorrowingRequest request = new BorrowingRequest();
        request.setAsset(asset);
        request.setRequester(actor);
        request.setRequestDate(LocalDate.now());
        request.setStartDate(startDate);
        request.setDueDate(dueDate);
        request.setPurpose(purpose.trim());
        request.setNotes(notes == null ? null : notes.trim());
        request.setStatus(BorrowingRequest.RequestStatus.PENDING);
        BorrowingRequest saved = requests.save(request);
        history.record(asset, actor, "BORROWING_REQUEST_CREATED",
                "طلب استعارة جديد من " + actor.getName() + " — الغرض: " + purpose.trim()
                        + "، من " + startDate + " إلى " + dueDate,
                "BORROWING_REQUEST", saved.getId());
        audit.log(actor, "BORROWING_REQUEST_CREATE", "BorrowingRequest", saved.getId(),
                "إنشاء طلب استعارة للأصل " + asset.getAssetTag());
        notifications.notifyPermissionHolders("BORROWING_APPROVE", "BORROWING_NEW",
                "طلب استعارة جديد", "طلب " + actor.getName() + " استعارة الأصل "
                        + asset.getAssetTag() + " (" + asset.getName() + ")",
                "BORROWING_REQUEST", saved.getId());
        return saved;
    }

    // ---------- تعديل الطلب قبل الاعتماد (FR-099) ----------

    public BorrowingRequest updateRequest(String actorEmail, Long requestId,
                                          LocalDate startDate, LocalDate dueDate,
                                          String purpose, String notes) {
        User actor = loadUser(actorEmail);
        BorrowingRequest request = getRequest(requestId);
        if (request.getStatus() != BorrowingRequest.RequestStatus.PENDING) {
            throw new IllegalStateException("لا يمكن تعديل الطلب بعد اعتماده — التعديل قبل الاعتماد فقط (FR-099)");
        }
        if (!request.getRequester().getId().equals(actor.getId())
                && !actor.hasPermission("BORROWING_APPROVE")) {
            throw new IllegalStateException("لا يحق لك تعديل هذا الطلب — لست صاحبه ولا معتمِداً");
        }
        validateDates(startDate, dueDate);
        if (purpose == null || purpose.isBlank()) {
            throw new IllegalArgumentException("الغرض من الاستعارة إلزامي (FR-088)");
        }
        String oldValues = "dueDate=" + request.getDueDate() + ", startDate=" + request.getStartDate();
        request.setStartDate(startDate);
        request.setDueDate(dueDate);
        request.setPurpose(purpose.trim());
        request.setNotes(notes == null ? null : notes.trim());
        BorrowingRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "BORROWING_REQUEST_UPDATED",
                "تعديل طلب الاستعارة — موعد الإرجاع الجديد: " + dueDate,
                oldValues, "dueDate=" + dueDate + ", startDate=" + startDate,
                "BORROWING_REQUEST", saved.getId());
        audit.log(actor, "BORROWING_REQUEST_UPDATE", "BorrowingRequest", saved.getId(),
                "تعديل طلب استعارة للأصل " + request.getAsset().getAssetTag());
        return saved;
    }

    // ---------- اعتماد / رفض (FR-094…FR-097) ----------

    public BorrowingRequest approve(String actorEmail, Long requestId) {
        User actor = loadUser(actorEmail);
        BorrowingRequest request = getRequest(requestId);
        if (request.getStatus() != BorrowingRequest.RequestStatus.PENDING) {
            throw new IllegalStateException("الطلب ليس معلّقاً — لا يمكن اعتماده (حالته: " + request.getStatusLabel() + ")");
        }
        if (request.getAsset().getStatus() != Asset.AssetStatus.AVAILABLE) {
            throw new IllegalStateException("لا يمكن اعتماد الطلب — الأصل لم يعد متاحاً (FR-095/FR-229)");
        }
        if (hasUnissuedApprovedRequest(request.getAsset())) {
            throw new IllegalStateException("يوجد طلب معتمد آخر على هذا الأصل لم يُسلَّم بعد — لا اعتمادان متعارضان (FR-090)");
        }
        request.setStatus(BorrowingRequest.RequestStatus.APPROVED);
        request.setApprovedBy(actor);
        request.setDecidedAt(LocalDateTime.now());
        BorrowingRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "BORROWING_REQUEST_APPROVED",
                "اعتماد طلب الاستعارة من " + actor.getName(),
                "BORROWING_REQUEST", saved.getId());
        audit.log(actor, "BORROWING_APPROVE", "BorrowingRequest", saved.getId(),
                "اعتماد طلب استعارة للأصل " + request.getAsset().getAssetTag());
        notifications.notify(request.getRequester(), "BORROWING_RESULT",
                "اعتُمد طلب استعارتك", "اعتُمد طلبك لاستعارة الأصل "
                        + request.getAsset().getAssetTag() + " — راجع أمين المستودع للتسليم",
                "BORROWING_REQUEST", saved.getId());
        return saved;
    }

    public BorrowingRequest reject(String actorEmail, Long requestId, String reason) {
        User actor = loadUser(actorEmail);
        BorrowingRequest request = getRequest(requestId);
        if (request.getStatus() != BorrowingRequest.RequestStatus.PENDING) {
            throw new IllegalStateException("الطلب ليس معلّقاً — لا يمكن رفضه (حالته: " + request.getStatusLabel() + ")");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("سبب الرفض إلزامي (FR-096)");
        }
        request.setStatus(BorrowingRequest.RequestStatus.REJECTED);
        request.setApprovedBy(actor);
        request.setDecidedAt(LocalDateTime.now());
        request.setRejectionReason(reason.trim());
        BorrowingRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "BORROWING_REQUEST_REJECTED",
                "رفض طلب الاستعارة من " + actor.getName() + " — السبب: " + reason.trim(),
                "BORROWING_REQUEST", saved.getId());
        audit.log(actor, "BORROWING_REJECT", "BorrowingRequest", saved.getId(),
                "رفض طلب استعارة للأصل " + request.getAsset().getAssetTag() + " — " + reason.trim());
        notifications.notify(request.getRequester(), "BORROWING_RESULT",
                "رُفض طلب استعارتك", "رُفض طلبك لاستعارة الأصل "
                        + request.getAsset().getAssetTag() + " — السبب: " + reason.trim(),
                "BORROWING_REQUEST", saved.getId());
        return saved;
    }

    // ---------- إلغاء الطلب (FR-098) ----------

    public BorrowingRequest cancel(String actorEmail, Long requestId) {
        User actor = loadUser(actorEmail);
        BorrowingRequest request = getRequest(requestId);
        if (request.getStatus() != BorrowingRequest.RequestStatus.PENDING
                && request.getStatus() != BorrowingRequest.RequestStatus.APPROVED) {
            throw new IllegalStateException("لا يمكن إلغاء الطلب — حالته: " + request.getStatusLabel());
        }
        if (!request.getRequester().getId().equals(actor.getId())
                && !actor.hasPermission("BORROWING_APPROVE")) {
            throw new IllegalStateException("لا يحق لك إلغاء هذا الطلب — لست صاحبه ولا معتمِداً");
        }
        request.setStatus(BorrowingRequest.RequestStatus.CANCELLED);
        BorrowingRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "BORROWING_REQUEST_CANCELLED",
                "إلغاء طلب الاستعارة بواسطة " + actor.getName(),
                "BORROWING_REQUEST", saved.getId());
        audit.log(actor, "BORROWING_CANCEL", "BorrowingRequest", saved.getId(),
                "إلغاء طلب استعارة للأصل " + request.getAsset().getAssetTag());
        return saved;
    }

    // ---------- التسليم (FR-103…FR-113) ----------

    public BorrowingRecord issue(String actorEmail, Long requestId,
                                 String checkoutCondition, String notes) {
        User actor = loadUser(actorEmail);
        BorrowingRequest request = getRequest(requestId);
        if (request.getStatus() != BorrowingRequest.RequestStatus.APPROVED) {
            throw new IllegalStateException("لا يمكن التسليم — الطلب غير معتمد (حالته: " + request.getStatusLabel() + ")");
        }
        Asset asset = request.getAsset();
        if (asset.getStatus() != Asset.AssetStatus.AVAILABLE) {
            throw new IllegalStateException("الأصل غير مؤهل للتسليم — حالته الحالية: " + asset.getStatus());
        }
        if (records.existsByAssetAndStatus(asset, BorrowingRecord.RecordStatus.ACTIVE)) {
            throw new IllegalStateException("الأصل مرتبط بإعارة نشطة — منع التسليم المكرر (FR-112)");
        }
        if (records.findByRequest(request).isPresent()) {
            throw new IllegalStateException("هذا الطلب سُلّم من قبل — لا تسليم مكرر");
        }
        BorrowingRecord record = new BorrowingRecord();
        record.setRequest(request);
        record.setAsset(asset);
        record.setBorrower(request.getRequester());
        record.setIssuedBy(actor);
        record.setBorrowedAt(LocalDateTime.now());
        record.setDueAt(endOfDay(request.getDueDate()));
        record.setCheckoutCondition(checkoutCondition == null || checkoutCondition.isBlank()
                ? "GOOD" : checkoutCondition.trim());
        record.setNotes(notes == null ? null : notes.trim());
        record.setStatus(BorrowingRecord.RecordStatus.ACTIVE);
        BorrowingRecord saved = records.save(record);
        asset.setStatus(Asset.AssetStatus.BORROWED);
        assets.save(asset);
        history.record(asset, actor, "BORROWING_ISSUED",
                "تسليم الأصل إلى " + request.getRequester().getName()
                        + " — موعد الإرجاع المتوقع: " + request.getDueDate()
                        + "، الحالة عند التسليم: " + saved.getCheckoutCondition(),
                "BORROWING_RECORD", saved.getId());
        audit.log(actor, "BORROWING_ISSUE", "BorrowingRecord", saved.getId(),
                "تسليم أصل " + asset.getAssetTag() + " إلى " + request.getRequester().getName());
        notifications.notify(request.getRequester(), "BORROWING_RESULT",
                "تم تسليم الأصل إليك", "سُلّم إليك الأصل " + asset.getAssetTag()
                        + " — موعد الإرجاع المتوقع: " + request.getDueDate(),
                "BORROWING_RECORD", saved.getId());
        return saved;
    }

    // ---------- الإرجاع (FR-114…FR-124) ----------

    public BorrowingRecord returnAsset(String actorEmail, Long recordId,
                                       String returnCondition, String notes) {
        User actor = loadUser(actorEmail);
        BorrowingRecord record = records.findById(recordId)
                .orElseThrow(() -> new IllegalArgumentException("سجل الإعارة غير موجود"));
        initializeRecord(record);
        if (record.getStatus() != BorrowingRecord.RecordStatus.ACTIVE) {
            throw new IllegalStateException("لا توجد إعارة نشطة — لا يمكن الإرجاع (FR-115)");
        }
        if (returnCondition == null || !RETURN_CONDITIONS.contains(returnCondition)) {
            throw new IllegalArgumentException("نتيجة الإرجاع غير صحيحة — اختر من قيم FR-120 الخمس");
        }
        boolean overdue = record.isOverdue();
        record.setReturnedAt(LocalDateTime.now());
        record.setReturnCondition(returnCondition);
        record.setReceivedBy(actor);
        record.setNotes(notes == null ? null : notes.trim());
        record.setStatus(BorrowingRecord.RecordStatus.RETURNED);
        BorrowingRecord saved = records.save(record);
        Asset asset = record.getAsset();
        String nextStatus;
        switch (returnCondition) {
            case "DAMAGED" -> {
                asset.setStatus(Asset.AssetStatus.DAMAGED);
                asset.setConditionStatus(Asset.ConditionStatus.DAMAGED);
                nextStatus = "تالف";
            }
            case "NEEDS_INSPECTION" -> {
                asset.setStatus(Asset.AssetStatus.MAINTENANCE);
                nextStatus = "تحت الصيانة (بانتظار الفحص)";
            }
            default -> {
                asset.setStatus(Asset.AssetStatus.AVAILABLE);
                nextStatus = "متاح";
            }
        }
        assets.save(asset);
        history.record(asset, actor, "BORROWING_RETURNED",
                "إرجاع الأصل من " + record.getBorrower().getName()
                        + " — النتيجة: " + saved.getReturnConditionLabel()
                        + (overdue ? " — متأخر عن موعد الإرجاع المتوقع " + record.getDueAt().toLocalDate() : " — في الموعد")
                        + " — الحالة التالية: " + nextStatus,
                "BORROWING_RECORD", saved.getId());
        audit.log(actor, "BORROWING_RETURN", "BorrowingRecord", saved.getId(),
                "إرجاع أصل " + asset.getAssetTag() + " — " + saved.getReturnConditionLabel()
                        + (overdue ? " (متأخر)" : ""));
        notifications.notify(record.getBorrower(), "BORROWING_RESULT",
                "تم استلام الأصل المُرجع", "استُلم الأصل " + asset.getAssetTag()
                        + " منك — النتيجة: " + saved.getReturnConditionLabel(),
                "BORROWING_RECORD", saved.getId());
        if (overdue) {
            notifications.notify(record.getBorrower(), "OVERDUE",
                    "إرجاع متأخر", "أرجعت الأصل " + asset.getAssetTag()
                            + " بعد موعد الإرجاع المتوقع " + record.getDueAt().toLocalDate(),
                    "BORROWING_RECORD", saved.getId());
        }
        return saved;
    }

    // ---------- التمديد (FR-100) ----------

    public BorrowingExtension requestExtension(String actorEmail, Long recordId,
                                               LocalDate newDueDate, String reason) {
        User actor = loadUser(actorEmail);
        BorrowingRecord record = records.findById(recordId)
                .orElseThrow(() -> new IllegalArgumentException("سجل الإعارة غير موجود"));
        initializeRecord(record);
        if (record.getStatus() != BorrowingRecord.RecordStatus.ACTIVE) {
            throw new IllegalStateException("التمديد للإعارة النشطة فقط — هذه الإعارة " + record.getStatusLabel());
        }
        if (!record.getBorrower().getId().equals(actor.getId())
                && !actor.hasPermission("BORROWING_APPROVE")) {
            throw new IllegalStateException("لا يحق لك طلب تمديد هذه الإعارة — لست المستعير ولا معتمِداً");
        }
        if (newDueDate == null) {
            throw new IllegalArgumentException("موعد الإرجاع الجديد إلزامي");
        }
        if (!newDueDate.isAfter(record.getDueAt().toLocalDate())) {
            throw new IllegalArgumentException("موعد الإرجاع الجديد يجب أن يكون بعد الموعد الحالي ("
                    + record.getDueAt().toLocalDate() + ")");
        }
        if (extensions.existsByBorrowingRecordAndStatus(record, BorrowingExtension.ExtensionStatus.PENDING)) {
            throw new IllegalStateException("يوجد طلب تمديد معلّق على هذه الإعارة — انتظر قراره أولاً");
        }
        BorrowingExtension extension = new BorrowingExtension();
        extension.setBorrowingRecord(record);
        extension.setRequestedBy(actor);
        extension.setRequestedDueAt(endOfDay(newDueDate));
        extension.setReason(reason == null ? null : reason.trim());
        extension.setStatus(BorrowingExtension.ExtensionStatus.PENDING);
        BorrowingExtension saved = extensions.save(extension);
        history.record(record.getAsset(), actor, "BORROWING_EXTENSION_REQUESTED",
                "طلب تمديد الإعارة إلى " + newDueDate + " بواسطة " + actor.getName()
                        + (reason != null && !reason.isBlank() ? " — السبب: " + reason.trim() : ""),
                "BORROWING_EXTENSION", saved.getId());
        audit.log(actor, "BORROWING_EXTEND_REQUEST", "BorrowingExtension", saved.getId(),
                "طلب تمديد إعارة أصل " + record.getAsset().getAssetTag() + " إلى " + newDueDate);
        return saved;
    }

    public BorrowingExtension decideExtension(String actorEmail, Long extensionId,
                                              boolean approve, String rejectionReason) {
        User actor = loadUser(actorEmail);
        BorrowingExtension extension = extensions.findById(extensionId)
                .orElseThrow(() -> new IllegalArgumentException("طلب التمديد غير موجود"));
        if (extension.getBorrowingRecord() != null) {
            initializeRecord(extension.getBorrowingRecord());
        }
        if (extension.getStatus() != BorrowingExtension.ExtensionStatus.PENDING) {
            throw new IllegalStateException("طلب التمديد ليس معلّقاً — حالته: " + extension.getStatusLabel());
        }
        BorrowingRecord record = extension.getBorrowingRecord();
        if (approve) {
            if (record.getStatus() != BorrowingRecord.RecordStatus.ACTIVE) {
                throw new IllegalStateException("لا يمكن اعتماد التمديد — الإعارة لم تعد نشطة");
            }
            LocalDateTime oldDue = record.getDueAt();
            record.setDueAt(extension.getRequestedDueAt());
            records.save(record);
            extension.setStatus(BorrowingExtension.ExtensionStatus.APPROVED);
            extension.setDecidedBy(actor);
            extension.setDecidedAt(LocalDateTime.now());
            extensions.save(extension);
            history.record(record.getAsset(), actor, "BORROWING_EXTENSION_APPROVED",
                    "اعتماد تمديد الإعارة من " + actor.getName()
                            + " — موعد الإرجاع الجديد: " + extension.getRequestedDueAt().toLocalDate()
                            + " (كان: " + oldDue.toLocalDate() + ")",
                    "oldDueAt=" + oldDue, "dueAt=" + extension.getRequestedDueAt(),
                    "BORROWING_EXTENSION", extension.getId());
            audit.log(actor, "BORROWING_EXTEND_APPROVE", "BorrowingExtension", extension.getId(),
                    "اعتماد تمديد إعارة أصل " + record.getAsset().getAssetTag());
        } else {
            if (rejectionReason == null || rejectionReason.isBlank()) {
                throw new IllegalArgumentException("سبب رفض التمديد إلزامي");
            }
            extension.setStatus(BorrowingExtension.ExtensionStatus.REJECTED);
            extension.setDecidedBy(actor);
            extension.setDecidedAt(LocalDateTime.now());
            extension.setRejectionReason(rejectionReason.trim());
            extensions.save(extension);
            history.record(record.getAsset(), actor, "BORROWING_EXTENSION_REJECTED",
                    "رفض تمديد الإعارة من " + actor.getName() + " — السبب: " + rejectionReason.trim(),
                    "BORROWING_EXTENSION", extension.getId());
            audit.log(actor, "BORROWING_EXTEND_REJECT", "BorrowingExtension", extension.getId(),
                    "رفض تمديد إعارة أصل " + record.getAsset().getAssetTag());
        }
        notifications.notify(record.getBorrower(), "BORROWING_RESULT",
                approve ? "اعتُمد تمديد إعارتك" : "رُفض تمديد إعارتك",
                approve ? "اعتُمد تمديد إعارة الأصل " + record.getAsset().getAssetTag()
                        + " — موعد الإرجاع الجديد: " + extension.getRequestedDueAt().toLocalDate()
                        : "رُفض تمديد إعارة الأصل " + record.getAsset().getAssetTag(),
                "BORROWING_EXTENSION", extension.getId());
        return extension;
    }

    // ---------- مساعدات ----------

    /**
     * تعارض FR-090: طلب معتمد لم يُسلَّم بعد (بلا سجل إعارة). الطلب
     * المعتمد الذي سُلّم فعلاً لا يحجب طلبات جديدة — وإلا ما أمكن
     * استعارة الأصل مرة ثانية بعد إرجاعه أبداً (اكتُشف باختبار الدفعة 2).
     */
    private boolean hasUnissuedApprovedRequest(Asset asset) {
        return requests.findByAssetAndStatus(asset, BorrowingRequest.RequestStatus.APPROVED)
                .stream().anyMatch(r -> records.findByRequest(r).isEmpty());
    }

    private void validateDates(LocalDate startDate, LocalDate dueDate) {
        if (startDate == null || dueDate == null) {
            throw new IllegalArgumentException("تاريخا الاستلام والإرجاع المتوقع إلزاميان (FR-088)");
        }
        if (startDate.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("تاريخ الاستلام لا يكون في الماضي");
        }
        if (dueDate.isBefore(startDate)) {
            throw new IllegalArgumentException("موعد الإرجاع المتوقع يجب أن يكون بعد تاريخ الاستلام");
        }
    }

    private void initializeRequest(BorrowingRequest request) {
        request.getAsset().getAssetTag();
        request.getAsset().getName();
        request.getRequester().getName();
        if (request.getApprovedBy() != null) {
            request.getApprovedBy().getName();
        }
    }

    private void initializeRecord(BorrowingRecord record) {
        record.getAsset().getAssetTag();
        record.getAsset().getName();
        record.getBorrower().getName();
        if (record.getRequest() != null) {
            record.getRequest().getId();
        }
        if (record.getIssuedBy() != null) {
            record.getIssuedBy().getName();
        }
        if (record.getReceivedBy() != null) {
            record.getReceivedBy().getName();
        }
    }
}
