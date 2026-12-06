package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.MaintenanceRecord;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.MaintenanceRecordRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * الصيانة والأعطال — §3.13 (FR-134…FR-154)، الدفعة 2.
 *
 * <p>التدفق: بلاغ عطل (FR-134/135) ← طلب صيانة (FR-137) بأولوية
 * (FR-139) ← إسناد لفني (FR-141) ← بدء (FR-142: الأصل يصير تحت
 * الصيانة وينشأ سجل إصلاح ببدايته FR-147) ← إكمال بتوثيق الإصلاح
 * والقطع والتكلفة والنتيجة والحالة النهائية (FR-143…148/150 — بلا
 * نتيجة فنية لا إغلاق، FR-154) ← مراجعة النتيجة (FR-151) ← إعادة
 * الأصل للخدمة بعد الاعتماد (FR-152).
 *
 * <p>قواعد موثقة:
 * <ul>
 *   <li>البلاغ على أي أصل غير خارج من الخدمة؛ الأصل المتقاعد لا
 *       تُفتح عليه صيانة.</li>
 *   <li>الإسناد لفني يملك MAINTENANCE_START فعلاً (لا يُسند لغير
 *       فني)؛ وإعادة الإسناد مسموحة ما دام الطلب مفتوحاً/مسنداً.</li>
 *   <li>البدء والإكمال للفني المسند إليه وحده (§2.3 ROLE-06:
 *       «مراجعة البلاغات المسندة»)؛ والبدء يحوّل الأصل إلى تحت
 *       الصيانة (§3.21) ويرفض إن كان الأصل مستعاراً (لا صيانة
 *       لأصل في يد مستعير قبل إرجاعه).</li>
 *   <li>الإكمال يشترط الإجراء المتخذ والنتيجة (FR-154)؛ والأصل
 *       يبقى تحت الصيانة بعد الإكمال — لا يعود للخدمة إلا بمراجعة
 *       تقبله (FR-152).</li>
 *   <li>المراجعة: قبول ← الأصل متاح إن كانت حالته النهائية سليمة
 *       (ممتاز/جيد/مقبول)، وتالف إن كانت تالفة، ويبقى تحت الصيانة
 *       إن كانت ضعيفة (يحتاج إجراءً إضافياً)؛ رفض ← الطلب يعود قيد
 *       التنفيذ ويُعاد إكماله.</li>
 *   <li>رفض بلاغ غير صحيح: لحامل MAINTENANCE_ASSIGN ما دام الطلب
 *       مفتوحاً/مسنداً، بسبب إلزامي.</li>
 * </ul>
 * كل خطوة تُسجَّل في سجل دورة حياة الأصل وفي سجل التدقيق.
 * المرفقات (صور العطل FR-136، تقرير الصيانة FR-149) من الدفعة 3 —
 * لا زر رفع هنا حتى تُبنى.
 */
@Service
@Transactional
public class MaintenanceService {

    private final MaintenanceRequestRepository requests;
    private final MaintenanceRecordRepository records;
    private final AssetRepository assets;
    private final UserRepository users;
    private final HistoryService history;
    private final AuditService audit;
    private final NotificationService notifications;

    public MaintenanceService(MaintenanceRequestRepository requests,
                              MaintenanceRecordRepository records,
                              AssetRepository assets,
                              UserRepository users,
                              HistoryService history,
                              AuditService audit,
                              NotificationService notifications) {
        this.requests = requests;
        this.records = records;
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

    // ---------- القوائم والعرض (FR-140) ----------

    /**
     * قائمة الصيانة حسب الصلاحية: حامل الإسناد أو التدقيق يرى الكل؛
     * الفني يرى المسندة إليه + المفتوحة غير المسندة؛ وغيرهما بلاغاته فقط.
     */
    @Transactional(readOnly = true)
    public List<MaintenanceRequest> listRequests(User actor,
                                                 MaintenanceRequest.MaintenanceStatus filter) {
        List<MaintenanceRequest> list;
        if (actor.hasPermission("MAINTENANCE_ASSIGN") || actor.hasPermission("AUDITLOGVIEW")) {
            list = filter == null
                    ? requests.findAll(org.springframework.data.domain.Sort.by(
                            org.springframework.data.domain.Sort.Direction.DESC, "reportedAt"))
                    : requests.findByStatusOrderByReportedAtDesc(filter);
        } else if (actor.hasPermission("MAINTENANCE_START")) {
            List<MaintenanceRequest> mine = requests.findByAssignedToOrderByReportedAtDesc(actor);
            List<MaintenanceRequest> openUnassigned = requests
                    .findByStatusAndAssignedToIsNullOrderByReportedAtDesc(
                            MaintenanceRequest.MaintenanceStatus.OPEN);
            list = new ArrayList<>(mine);
            for (MaintenanceRequest r : openUnassigned) {
                if (list.stream().noneMatch(x -> x.getId().equals(r.getId()))) {
                    list.add(r);
                }
            }
            list.sort((a, b) -> b.getReportedAt().compareTo(a.getReportedAt()));
            if (filter != null) {
                list = list.stream().filter(r -> r.getStatus() == filter).toList();
            }
        } else {
            list = requests.findByReportedByOrderByReportedAtDesc(actor);
            if (filter != null) {
                list = list.stream().filter(r -> r.getStatus() == filter).toList();
            }
        }
        list.forEach(this::initializeRequest);
        return list;
    }

    @Transactional(readOnly = true)
    public MaintenanceRequest getRequest(Long id) {
        MaintenanceRequest request = requests.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("طلب الصيانة غير موجود"));
        initializeRequest(request);
        return request;
    }

    /** عرض بلاغ: مُبلِّغه، أو الفني المسند، أو حامل الإسناد/المراجعة/التدقيق (FR-140). */
    public void requireCanViewRequest(User actor, MaintenanceRequest request) {
        boolean allowed = (request.getReportedBy() != null
                && request.getReportedBy().getId().equals(actor.getId()))
                || (request.getAssignedTo() != null
                && request.getAssignedTo().getId().equals(actor.getId()))
                || actor.hasPermission("MAINTENANCE_ASSIGN")
                || actor.hasPermission("MAINTENANCE_REVIEW")
                || actor.hasPermission("AUDITLOGVIEW");
        if (!allowed) {
            throw new IllegalStateException("لا يحق لك عرض هذا البلاغ — ليس بلاغك ولا مسنداً إليك");
        }
    }

    @Transactional(readOnly = true)
    public List<MaintenanceRecord> recordsForRequest(MaintenanceRequest request) {
        List<MaintenanceRecord> list = records.findByMaintenanceRequestOrderByCreatedAtAsc(request);
        list.forEach(r -> {
            if (r.getTechnician() != null) {
                r.getTechnician().getName();
            }
        });
        return list;
    }

    /** كل فنيي الصيانة — لقائمة الإسناد (حاملو MAINTENANCE_START فعلاً). */
    @Transactional(readOnly = true)
    public List<User> technicians() {
        List<User> all = users.findAll();
        List<User> techs = all.stream()
                .filter(u -> u.hasPermission("MAINTENANCE_START"))
                .sorted((a, b) -> a.getName().compareTo(b.getName()))
                .toList();
        techs.forEach(u -> u.getRoles().size());
        return techs;
    }

    // ---------- بلاغ عطل / طلب صيانة (FR-134…FR-139) ----------

    public MaintenanceRequest createReport(String actorEmail, Long assetId,
                                           String title, String description,
                                           String issueType,
                                           MaintenanceRequest.Priority priority) {
        User actor = loadUser(actorEmail);
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        if (asset.getStatus() == Asset.AssetStatus.RETIRED) {
            throw new IllegalStateException("الأصل خارج من الخدمة — لا تُفتح عليه صيانة");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("عنوان البلاغ إلزامي (FR-135)");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("وصف العطل إلزامي (FR-135)");
        }
        MaintenanceRequest request = new MaintenanceRequest();
        request.setAsset(asset);
        request.setReportedBy(actor);
        request.setTitle(title.trim());
        request.setDescription(description.trim());
        request.setIssueType(issueType == null || issueType.isBlank() ? null : issueType.trim());
        request.setPriority(priority == null ? MaintenanceRequest.Priority.MEDIUM : priority);
        request.setStatus(MaintenanceRequest.MaintenanceStatus.OPEN);
        request.setReportedAt(LocalDateTime.now());
        MaintenanceRequest saved = requests.save(request);
        history.record(asset, actor, "MAINTENANCE_REPORTED",
                "بلاغ عطل من " + actor.getName() + " — " + title.trim()
                        + " (الأولوية: " + saved.getPriorityLabel() + ")",
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_CREATE", "MaintenanceRequest", saved.getId(),
                "بلاغ عطل على أصل " + asset.getAssetTag() + " — " + title.trim());
        notifications.notifyPermissionHolders("MAINTENANCE_ASSIGN", "MAINTENANCE_REPORT",
                "بلاغ عطل جديد", "أبلغ " + actor.getName() + " عن عطل في الأصل "
                        + asset.getAssetTag() + " — " + title.trim(),
                "MAINTENANCE_REQUEST", saved.getId());
        return saved;
    }

    /** تعديل بلاغ (FR-142): مفتوح/مسند فقط؛ مُبلِّغه أو الفني المسند أو حامل الإسناد. */
    public MaintenanceRequest updateReport(String actorEmail, Long requestId,
                                           String title, String description,
                                           String issueType,
                                           MaintenanceRequest.Priority priority) {
        User actor = loadUser(actorEmail);
        MaintenanceRequest request = getRequest(requestId);
        if (request.getStatus() != MaintenanceRequest.MaintenanceStatus.OPEN
                && request.getStatus() != MaintenanceRequest.MaintenanceStatus.ASSIGNED) {
            throw new IllegalStateException("لا يمكن تعديل البلاغ — حالته: " + request.getStatusLabel());
        }
        boolean allowed = (request.getReportedBy() != null
                && request.getReportedBy().getId().equals(actor.getId()))
                || (request.getAssignedTo() != null
                && request.getAssignedTo().getId().equals(actor.getId()))
                || actor.hasPermission("MAINTENANCE_ASSIGN");
        if (!allowed) {
            throw new IllegalStateException("لا يحق لك تعديل هذا البلاغ");
        }
        if (title == null || title.isBlank() || description == null || description.isBlank()) {
            throw new IllegalArgumentException("عنوان البلاغ ووصف العطل إلزاميان (FR-135)");
        }
        request.setTitle(title.trim());
        request.setDescription(description.trim());
        request.setIssueType(issueType == null || issueType.isBlank() ? null : issueType.trim());
        request.setPriority(priority == null ? request.getPriority() : priority);
        MaintenanceRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "MAINTENANCE_UPDATED",
                "تعديل بلاغ الصيانة بواسطة " + actor.getName(),
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_UPDATE", "MaintenanceRequest", saved.getId(),
                "تعديل بلاغ صيانة على أصل " + request.getAsset().getAssetTag());
        return saved;
    }

    // ---------- الإسناد (FR-141) ----------

    public MaintenanceRequest assign(String actorEmail, Long requestId, Long technicianId) {
        User actor = loadUser(actorEmail);
        MaintenanceRequest request = getRequest(requestId);
        if (request.getStatus() != MaintenanceRequest.MaintenanceStatus.OPEN
                && request.getStatus() != MaintenanceRequest.MaintenanceStatus.ASSIGNED) {
            throw new IllegalStateException("لا يمكن الإسناد — حالة الطلب: " + request.getStatusLabel());
        }
        User technician = users.findById(technicianId)
                .orElseThrow(() -> new IllegalArgumentException("الفني غير موجود"));
        technician.getRoles().forEach(r -> r.getPermissions().size());
        if (!technician.hasPermission("MAINTENANCE_START")) {
            throw new IllegalStateException("المسند إليه ليس فني صيانة — الإسناد للفنيين فقط (FR-141)");
        }
        request.setAssignedTo(technician);
        request.setStatus(MaintenanceRequest.MaintenanceStatus.ASSIGNED);
        MaintenanceRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "MAINTENANCE_ASSIGNED",
                "إسناد طلب الصيانة إلى الفني " + technician.getName() + " بواسطة " + actor.getName(),
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_ASSIGN", "MaintenanceRequest", saved.getId(),
                "إسناد صيانة أصل " + request.getAsset().getAssetTag() + " إلى " + technician.getName());
        notifications.notify(technician, "MAINTENANCE_ASSIGNED",
                "أُسندت إليك صيانة", "أُسند إليك طلب صيانة الأصل "
                        + request.getAsset().getAssetTag() + " — " + request.getTitle(),
                "MAINTENANCE_REQUEST", saved.getId());
        return saved;
    }

    /** رفض بلاغ غير صحيح — لحامل الإسناد، بسبب إلزامي. */
    public MaintenanceRequest rejectReport(String actorEmail, Long requestId, String reason) {
        User actor = loadUser(actorEmail);
        MaintenanceRequest request = getRequest(requestId);
        if (request.getStatus() != MaintenanceRequest.MaintenanceStatus.OPEN
                && request.getStatus() != MaintenanceRequest.MaintenanceStatus.ASSIGNED) {
            throw new IllegalStateException("لا يمكن رفض البلاغ — حالته: " + request.getStatusLabel());
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("سبب رفض البلاغ إلزامي");
        }
        request.setStatus(MaintenanceRequest.MaintenanceStatus.REJECTED);
        request.setReviewNotes(reason.trim());
        MaintenanceRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "MAINTENANCE_REJECTED",
                "رفض بلاغ الصيانة من " + actor.getName() + " — السبب: " + reason.trim(),
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_REJECT", "MaintenanceRequest", saved.getId(),
                "رفض بلاغ صيانة على أصل " + request.getAsset().getAssetTag());
        return saved;
    }

    // ---------- البدء (FR-142/147) ----------

    public MaintenanceRequest start(String actorEmail, Long requestId) {
        User actor = loadUser(actorEmail);
        MaintenanceRequest request = getRequest(requestId);
        if (request.getStatus() != MaintenanceRequest.MaintenanceStatus.ASSIGNED) {
            throw new IllegalStateException("البدء بعد الإسناد فقط — حالة الطلب: " + request.getStatusLabel());
        }
        if (request.getAssignedTo() == null
                || !request.getAssignedTo().getId().equals(actor.getId())) {
            throw new IllegalStateException("البدء للفني المسند إليه وحده (§2.3 ROLE-06)");
        }
        Asset asset = request.getAsset();
        if (asset.getStatus() == Asset.AssetStatus.BORROWED) {
            throw new IllegalStateException("الأصل مستعار حالياً — أرجعه أولاً قبل بدء الصيانة");
        }
        request.setStatus(MaintenanceRequest.MaintenanceStatus.IN_PROGRESS);
        MaintenanceRequest saved = requests.save(request);
        MaintenanceRecord record = new MaintenanceRecord();
        record.setMaintenanceRequest(saved);
        record.setAsset(asset);
        record.setTechnician(actor);
        record.setStartedAt(LocalDateTime.now());
        records.save(record);
        asset.setStatus(Asset.AssetStatus.MAINTENANCE);
        assets.save(asset);
        history.record(asset, actor, "MAINTENANCE_STARTED",
                "بدء صيانة الأصل بواسطة الفني " + actor.getName() + " — الأصل صار تحت الصيانة",
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_START", "MaintenanceRequest", saved.getId(),
                "بدء صيانة أصل " + asset.getAssetTag());
        return saved;
    }

    // ---------- الإكمال (FR-143…FR-150/154) ----------

    public MaintenanceRequest complete(String actorEmail, Long requestId,
                                       String actionTaken, String partsUsed,
                                       BigDecimal cost, String currency,
                                       String result, String finalCondition, String notes) {
        User actor = loadUser(actorEmail);
        MaintenanceRequest request = getRequest(requestId);
        if (request.getStatus() != MaintenanceRequest.MaintenanceStatus.IN_PROGRESS) {
            throw new IllegalStateException("الإكمال بعد البدء فقط — حالة الطلب: " + request.getStatusLabel());
        }
        if (request.getAssignedTo() == null
                || !request.getAssignedTo().getId().equals(actor.getId())) {
            throw new IllegalStateException("الإكمال للفني المسند إليه وحده (§2.3 ROLE-06)");
        }
        if (actionTaken == null || actionTaken.isBlank()) {
            throw new IllegalArgumentException("إجراءات الإصلاح إلزامية — لا إغلاق بلا توثيق (FR-154)");
        }
        if (result == null || result.isBlank()) {
            throw new IllegalArgumentException("نتيجة الصيانة إلزامية — لا إغلاق بلا نتيجة فنية (FR-148/154)");
        }
        if (finalCondition == null || finalCondition.isBlank()) {
            throw new IllegalArgumentException("الحالة النهائية للأصل إلزامية (توصية فنية — FR-150)");
        }
        MaintenanceRecord record = records
                .findFirstByMaintenanceRequestOrderByCreatedAtDesc(request)
                .orElseGet(() -> {
                    MaintenanceRecord created = new MaintenanceRecord();
                    created.setMaintenanceRequest(request);
                    created.setAsset(request.getAsset());
                    created.setTechnician(actor);
                    created.setStartedAt(LocalDateTime.now());
                    return created;
                });
        record.setActionTaken(actionTaken.trim());
        record.setPartsUsed(partsUsed == null || partsUsed.isBlank() ? null : partsUsed.trim());
        record.setCost(cost);
        record.setCurrency(currency == null || currency.isBlank() ? null : currency.trim().toUpperCase());
        record.setResult(result.trim());
        record.setFinalCondition(finalCondition.trim());
        record.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        record.setCompletedAt(LocalDateTime.now());
        records.save(record);
        request.setStatus(MaintenanceRequest.MaintenanceStatus.COMPLETED);
        request.setCompletedAt(LocalDateTime.now());
        MaintenanceRequest saved = requests.save(request);
        Asset asset = request.getAsset();
        if ("DAMAGED".equals(finalCondition.trim())) {
            asset.setStatus(Asset.AssetStatus.DAMAGED);
            asset.setConditionStatus(Asset.ConditionStatus.DAMAGED);
            assets.save(asset);
        }
        history.record(asset, actor, "MAINTENANCE_COMPLETED",
                "إكمال صيانة الأصل بواسطة الفني " + actor.getName()
                        + " — النتيجة: " + result.trim()
                        + " — الحالة النهائية: " + finalCondition.trim()
                        + " — الأصل يبقى تحت الصيانة حتى مراجعة النتيجة (FR-152)",
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_COMPLETE", "MaintenanceRequest", saved.getId(),
                "إكمال صيانة أصل " + asset.getAssetTag() + " — النتيجة: " + result.trim());
        notifications.notify(request.getReportedBy(), "MAINTENANCE_UPDATE",
                "تحديث صيانة", "اكتملت صيانة الأصل " + asset.getAssetTag()
                        + " — النتيجة: " + result.trim() + " (بانتظار المراجعة)",
                "MAINTENANCE_REQUEST", saved.getId());
        return saved;
    }

    // ---------- مراجعة النتيجة وإعادة الأصل للخدمة (FR-151/152) ----------

    public MaintenanceRequest review(String actorEmail, Long requestId,
                                     boolean approve, String reviewNotes) {
        User actor = loadUser(actorEmail);
        MaintenanceRequest request = getRequest(requestId);
        if (request.getStatus() != MaintenanceRequest.MaintenanceStatus.COMPLETED) {
            throw new IllegalStateException("المراجعة بعد الإكمال فقط — حالة الطلب: " + request.getStatusLabel());
        }
        if (approve) {
            request.setReviewOutcome(MaintenanceRequest.ReviewOutcome.APPROVED);
            request.setReviewedBy(actor);
            request.setReviewedAt(LocalDateTime.now());
            request.setReviewNotes(reviewNotes == null || reviewNotes.isBlank()
                    ? null : reviewNotes.trim());
            MaintenanceRequest saved = requests.save(request);
            Asset asset = request.getAsset();
            String finalCondition = recordsForRequest(saved).stream()
                    .map(MaintenanceRecord::getFinalCondition)
                    .filter(c -> c != null)
                    .reduce((first, second) -> second)
                    .orElse(null);
            String nextStatus;
            if ("DAMAGED".equals(finalCondition)) {
                asset.setStatus(Asset.AssetStatus.DAMAGED);
                asset.setConditionStatus(Asset.ConditionStatus.DAMAGED);
                nextStatus = "تالف";
            } else if ("EXCELLENT".equals(finalCondition) || "GOOD".equals(finalCondition)
                    || "FAIR".equals(finalCondition)) {
                asset.setStatus(Asset.AssetStatus.AVAILABLE);
                nextStatus = "متاح";
            } else {
                nextStatus = "تحت الصيانة (الحالة النهائية ضعيفة — يلزم إجراء إضافي)";
            }
            assets.save(asset);
            history.record(asset, actor, "MAINTENANCE_REVIEWED",
                    "مراجعة نتيجة الصيانة وقبولها من " + actor.getName()
                            + " — الأصل عاد: " + nextStatus,
                    "MAINTENANCE_REQUEST", saved.getId());
            audit.log(actor, "MAINTENANCE_REVIEW", "MaintenanceRequest", saved.getId(),
                    "قبول نتيجة صيانة أصل " + asset.getAssetTag() + " — الأصل: " + nextStatus);
            notifications.notify(request.getReportedBy(), "MAINTENANCE_UPDATE",
                    "تحديث صيانة", "قُبلت نتيجة صيانة الأصل " + asset.getAssetTag()
                            + " — الأصل: " + nextStatus,
                    "MAINTENANCE_REQUEST", saved.getId());
            return saved;
        }
        if (reviewNotes == null || reviewNotes.isBlank()) {
            throw new IllegalArgumentException("ملاحظات الرفض إلزامية عند رفض نتيجة الصيانة");
        }
        request.setReviewOutcome(MaintenanceRequest.ReviewOutcome.REJECTED);
        request.setReviewedBy(actor);
        request.setReviewedAt(LocalDateTime.now());
        request.setReviewNotes(reviewNotes.trim());
        request.setStatus(MaintenanceRequest.MaintenanceStatus.IN_PROGRESS);
        request.setCompletedAt(null);
        MaintenanceRequest saved = requests.save(request);
        history.record(request.getAsset(), actor, "MAINTENANCE_REVIEW_REJECTED",
                "رفض نتيجة الصيانة من " + actor.getName() + " — الملاحظات: " + reviewNotes.trim()
                        + " — الطلب عاد قيد التنفيذ",
                "MAINTENANCE_REQUEST", saved.getId());
        audit.log(actor, "MAINTENANCE_REVIEW", "MaintenanceRequest", saved.getId(),
                "رفض نتيجة صيانة أصل " + request.getAsset().getAssetTag());
        notifications.notify(request.getReportedBy(), "MAINTENANCE_UPDATE",
                "تحديث صيانة", "رُفضت نتيجة صيانة الأصل " + request.getAsset().getAssetTag()
                        + " — الطلب عاد قيد التنفيذ",
                "MAINTENANCE_REQUEST", saved.getId());
        if (request.getAssignedTo() != null) {
            notifications.notify(request.getAssignedTo(), "MAINTENANCE_UPDATE",
                    "تحديث صيانة", "رُفضت نتيجة صيانتك للأصل " + request.getAsset().getAssetTag()
                            + " — أعد تنفيذها",
                    "MAINTENANCE_REQUEST", saved.getId());
        }
        return saved;
    }

    private void initializeRequest(MaintenanceRequest request) {
        request.getAsset().getAssetTag();
        request.getAsset().getName();
        if (request.getReportedBy() != null) {
            request.getReportedBy().getName();
        }
        if (request.getAssignedTo() != null) {
            request.getAssignedTo().getName();
        }
        if (request.getReviewedBy() != null) {
            request.getReviewedBy().getName();
        }
    }
}
