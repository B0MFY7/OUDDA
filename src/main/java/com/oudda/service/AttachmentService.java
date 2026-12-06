package com.oudda.service;

import com.oudda.config.AttachmentProperties;
import com.oudda.model.Asset;
import com.oudda.model.AssetInspection;
import com.oudda.model.Attachment;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetInspectionRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.AttachmentRepository;
import com.oudda.repository.BorrowingRequestRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * المرفقات والملفات — §3.20 (FR-222…FR-228)، الدفعة 3.
 *
 * <p>الصلاحيات (FR-222/225/227): SRS §2.6 يعرّف 81 رمزاً بلا أي رمز
 * خاص بالمرفقات، فلا رمز جديد هنا إطلاقاً — المرفق يرث صلاحيات سجله
 * الأب حرفياً، وعلى مستوى الخادم (NFR-011) لا بإخفاء الأزرار فقط:
 * <ul>
 *   <li>الأصل: العرض ASSET_VIEW؛ الرفع/الحذف ASSET_UPDATE.</li>
 *   <li>طلب الاستعارة: العرض كقاعدة العرض في BorrowingService
 *       (صاحبه أو المعتمِد أو مسؤول التسليم)؛ الرفع/الحذف كقاعدة
 *       التعديل (صاحبه أو المعتمِد).</li>
 *   <li>بلاغ الصيانة: العرض كقاعدة العرض في MaintenanceService
 *       (مُبلِّغه أو فنيه أو حامل الإسناد/المراجعة/التدقيق)؛ الرفع/الحذف
 *       كقاعدة التعديل (مُبلِّغه أو فنيه أو حامل الإسناد).</li>
 *   <li>الفحص: العرض كقاعدة العرض في InspectionService (فاحصه أو
 *       المراجِع أو المدقق)؛ الرفع/الحذف كقاعدة التعديل (فاحصه أو
 *       حامل INSPECTION_UPDATE).</li>
 * </ul>
 * <p>التحقق (FR-223/224 + NFR-015): الامتداد من قائمة مسموح بها،
 * والبصمة السحرية (magic bytes) للصور وPDF وعائلة ZIP وOLE، والحجم
 * الأقصى من الإعدادات (الافتراضي 10 م.ب)، واسم الملف يُنظَّف ولا يصل
 * إلى نظام الملفات إطلاقاً — الاسم المخزّن مولّد (UUID).
 * <p>الحماية (FR-228): لا وصول مباشر للملفات — التخزين خارج مسارات
 * الويب الثابتة، والتنزيل/العرض عبر المتحكم فقط بعد تحقق الصلاحية.
 * <p>الحذف (FR-227): حذف منطقي للسجل + حذف بايتات الملف + توثيق في
 * سجل التدقيق (وسجل دورة حياة الأصل) — سياسة الاحتفاظ نفسها من
 * الإعدادات (الدفعة 5، FR-213) ولم تُعتمد بعد، فسلوك البايتات
 * موثق هنا بانتظارها.
 */
@Service
@Transactional
public class AttachmentService {

    /** أنواع السجلات الأب المقبولة — الجرد يأتي في الدفعة 4 مع واجهته. */
    public static final String TYPE_ASSET = "ASSET";
    public static final String TYPE_BORROWING_REQUEST = "BORROWING_REQUEST";
    public static final String TYPE_MAINTENANCE_REQUEST = "MAINTENANCE_REQUEST";
    public static final String TYPE_INSPECTION = "INSPECTION";

    public static final List<String> ATTACHABLE_TYPES = List.of(
            TYPE_ASSET, TYPE_BORROWING_REQUEST, TYPE_MAINTENANCE_REQUEST, TYPE_INSPECTION);

    /** النوع MIME الكنسي لكل امتداد مسموح — لا يُؤخذ أي نوع من المستخدم إطلاقاً. */
    public static final Map<String, String> MIME_BY_EXTENSION = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("csv", "text/csv; charset=utf-8"),
            Map.entry("zip", "application/zip"));

    private final AttachmentRepository attachments;
    private final AttachmentStorage storage;
    private final AttachmentProperties props;
    private final UserRepository users;
    private final AssetRepository assets;
    private final BorrowingRequestRepository borrowingRequests;
    private final MaintenanceRequestRepository maintenanceRequests;
    private final AssetInspectionRepository inspections;
    private final BorrowingService borrowingService;
    private final MaintenanceService maintenanceService;
    private final InspectionService inspectionService;
    private final HistoryService history;
    private final AuditService audit;
    private final SettingsService settings;

    public AttachmentService(AttachmentRepository attachments,
                             AttachmentStorage storage,
                             AttachmentProperties props,
                             UserRepository users,
                             AssetRepository assets,
                             BorrowingRequestRepository borrowingRequests,
                             MaintenanceRequestRepository maintenanceRequests,
                             AssetInspectionRepository inspections,
                             BorrowingService borrowingService,
                             MaintenanceService maintenanceService,
                             InspectionService inspectionService,
                             HistoryService history,
                             AuditService audit,
                             SettingsService settings) {
        this.attachments = attachments;
        this.storage = storage;
        this.props = props;
        this.users = users;
        this.assets = assets;
        this.borrowingRequests = borrowingRequests;
        this.maintenanceRequests = maintenanceRequests;
        this.inspections = inspections;
        this.borrowingService = borrowingService;
        this.maintenanceService = maintenanceService;
        this.inspectionService = inspectionService;
        this.history = history;
        this.audit = audit;
        this.settings = settings;
    }

    /** الحد الأقصى للحجم من الإعدادات (FR-213) — بديله خصائص الدفعة 3. */
    long maxSizeBytes() {
        return settings.attachmentMaxSizeBytes();
    }

    /** الأنواع المسموحة من الإعدادات (FR-213) — بديلها خصائص الدفعة 3. */
    java.util.List<String> allowedExtensions() {
        return settings.attachmentAllowedExtensions();
    }

    public User loadUser(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        user.getRoles().size();
        user.getRoles().forEach(r -> r.getPermissions().size());
        return user;
    }

    // ---------- العرض (FR-225/226) ----------

    /** مرفقات سجل واحد — الأحدث أولاً (FR-226: كل ملف مربوط بسجله). */
    @Transactional(readOnly = true)
    public List<Attachment> listFor(String attachableType, Long attachableId) {
        requireKnownType(attachableType);
        return attachments.findByAttachableTypeAndAttachableIdOrderByCreatedAtDesc(
                attachableType, attachableId);
    }

    /** هل يستطيع المستخدم عرض مرفقات هذا السجل؟ (يُستخدم لإظهار زر الرفع في القوالب). */
    public boolean canUpload(String actorEmail, String attachableType, Long attachableId) {
        try {
            User actor = loadUser(actorEmail);
            requireCanManage(actor, attachableType, attachableId);
            return true;
        } catch (IllegalArgumentException | IllegalStateException e) {
            return false;
        }
    }

    /** التحقق من صلاحية عرض مرفق واحد — يرمي عند المنع (FR-225/228). */
    public void requireCanView(User actor, Attachment attachment) {
        requireCanView(actor, attachment.getAttachableType(), attachment.getAttachableId());
    }

    /** التحقق من صلاحية عرض مرفقات سجل — يرمي عند المنع. */
    public void requireCanView(User actor, String attachableType, Long attachableId) {
        switch (attachableType) {
            case TYPE_ASSET -> {
                requireAsset(attachableId);
                if (!actor.hasPermission("ASSET_VIEW")) {
                    throw new IllegalStateException("لا يحق لك عرض مرفقات هذا الأصل");
                }
            }
            case TYPE_BORROWING_REQUEST -> borrowingService.requireCanViewRequest(
                    actor, requireBorrowingRequest(attachableId));
            case TYPE_MAINTENANCE_REQUEST -> maintenanceService.requireCanViewRequest(
                    actor, requireMaintenanceRequest(attachableId));
            case TYPE_INSPECTION -> inspectionService.requireCanViewInspection(
                    actor, requireInspection(attachableId));
            default -> throw new IllegalArgumentException("نوع السجل المرتبط غير معروف: " + attachableType);
        }
    }

    /** التحقق من صلاحية رفع/حذف مرفق على سجل — يرمي عند المنع (FR-222/227). */
    public void requireCanManage(User actor, String attachableType, Long attachableId) {
        switch (attachableType) {
            case TYPE_ASSET -> {
                requireAsset(attachableId);
                if (!actor.hasPermission("ASSET_UPDATE")) {
                    throw new IllegalStateException("لا يحق لك رفع مرفقات على هذا الأصل — يلزم صلاحية تعديل الأصول");
                }
            }
            case TYPE_BORROWING_REQUEST -> {
                BorrowingRequest request = requireBorrowingRequest(attachableId);
                if (!request.getRequester().getId().equals(actor.getId())
                        && !actor.hasPermission("BORROWING_APPROVE")) {
                    throw new IllegalStateException("لا يحق لك رفع مرفقات على هذا الطلب — لست صاحبه ولا معتمِداً");
                }
            }
            case TYPE_MAINTENANCE_REQUEST -> {
                MaintenanceRequest request = requireMaintenanceRequest(attachableId);
                boolean allowed = (request.getReportedBy() != null
                        && request.getReportedBy().getId().equals(actor.getId()))
                        || (request.getAssignedTo() != null
                        && request.getAssignedTo().getId().equals(actor.getId()))
                        || actor.hasPermission("MAINTENANCE_ASSIGN");
                if (!allowed) {
                    throw new IllegalStateException("لا يحق لك رفع مرفقات على هذا البلاغ");
                }
            }
            case TYPE_INSPECTION -> {
                AssetInspection inspection = requireInspection(attachableId);
                if ((inspection.getInspectedBy() == null
                        || !inspection.getInspectedBy().getId().equals(actor.getId()))
                        && !actor.hasPermission("INSPECTION_UPDATE")) {
                    throw new IllegalStateException("لا يحق لك رفع مرفقات على هذا الفحص — لست فاحصه");
                }
            }
            default -> throw new IllegalArgumentException("نوع السجل المرتبط غير معروف: " + attachableType);
        }
    }

    // ---------- الرفع (FR-222…FR-224) ----------

    /**
     * رفع ملف وربطه بسجل — يتحقق من النوع والحجم والبصمة السحرية قبل
     * الحفظ، ويحفظ البايتات باسم مولّد، ويسجّل في سجل دورة الحياة
     * والتدقيق. أي فشل تحقق يرمي قبل حفظ أي بايت (FR-229/FR-234:
     * لا مرفق غير مكتمل يُسجَّل).
     */
    public Attachment upload(String actorEmail, String attachableType, Long attachableId,
                             MultipartFile file) {
        User actor = loadUser(actorEmail);
        requireKnownType(attachableType);
        requireCanManage(actor, attachableType, attachableId);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("اختر ملفاً غير فارغ لرفعه");
        }
        if (file.getSize() > maxSizeBytes()) {
            throw new IllegalArgumentException("حجم الملف يتجاوز الحد الأقصى ("
                    + formatSize(maxSizeBytes()) + ")");
        }
        String originalName = cleanFileName(file.getOriginalFilename());
        String extension = extensionOf(originalName);
        if (!props.getAllowedExtensions().contains(extension)) {
            throw new IllegalArgumentException("نوع الملف غير مسموح به — الأنواع المسموح بها: "
                    + String.join("، ", props.getAllowedExtensions()));
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("تعذّرت قراءة الملف المرفوع", e);
        }
        if (bytes.length == 0) {
            throw new IllegalArgumentException("الملف فارغ — لا يُقبل");
        }
        if (bytes.length > maxSizeBytes()) {
            throw new IllegalArgumentException("حجم الملف يتجاوز الحد الأقصى ("
                    + formatSize(maxSizeBytes()) + ")");
        }
        validateMagicBytes(extension, bytes);
        String storedPath = storage.store(bytes, extension);
        Attachment attachment = new Attachment();
        attachment.setAttachableType(attachableType);
        attachment.setAttachableId(attachableId);
        attachment.setFileName(originalName);
        attachment.setFileType(MIME_BY_EXTENSION.get(extension));
        attachment.setFileSize((long) bytes.length);
        attachment.setStoragePath(storedPath);
        attachment.setUploadedBy(actor);
        Attachment saved = attachments.save(attachment);
        Asset asset = relatedAsset(attachableType, attachableId);
        if (asset != null) {
            history.record(asset, actor, "ATTACHMENT_UPLOADED",
                    "رفع مرفق «" + originalName + "» (" + formatSize(bytes.length) + ")",
                    "ATTACHMENT", saved.getId());
        }
        audit.log(actor, "ATTACHMENT_UPLOAD", "Attachment", saved.getId(),
                "رفع مرفق «" + originalName + "» على " + attachableType + " #" + attachableId);
        return saved;
    }

    // ---------- التنزيل/العرض (FR-225/228) ----------

    /** ملف مرفق واحد بعد تحقق الصلاحية — للتنزيل أو العرض. */
    @Transactional(readOnly = true)
    public Attachment getForAccess(String actorEmail, Long attachmentId) {
        User actor = loadUser(actorEmail);
        Attachment attachment = attachments.findById(attachmentId)
                .orElseThrow(() -> new IllegalArgumentException("المرفق غير موجود"));
        requireCanView(actor, attachment);
        return attachment;
    }

    /** بايتات الملف بعد تحقق الصلاحية — لا وصول مباشر إطلاقاً (FR-228). */
    @Transactional(readOnly = true)
    public byte[] bytesFor(String actorEmail, Long attachmentId) {
        Attachment attachment = getForAccess(actorEmail, attachmentId);
        return storage.load(attachment.getStoragePath());
    }

    /** هل المرفق صورة أو PDF فيُعرض داخل المتصفح، أم يُنزَّل فقط؟ */
    public boolean isInlineViewable(Attachment attachment) {
        return attachment.isInlineViewable();
    }

    /** هل المرفق صورة (يُعرض كصورة مصغرة، FR-054). */
    public boolean isImage(Attachment attachment) {
        return attachment.isImage();
    }

    // ---------- الحذف (FR-227) ----------

    /**
     * حذف مرفق: حذف منطقي للسجل + حذف بايتات الملف + توثيق في التدقيق
     * وسجل دورة الحياة. البايتات تُحذف لأن سياسة الاحتفاظ لم تُعتمد
     * بعد (الدفعة 5)؛ بيانات السجل الوصفية تبقى محذوفة منطقياً.
     */
    public void delete(String actorEmail, Long attachmentId) {
        User actor = loadUser(actorEmail);
        Attachment attachment = attachments.findById(attachmentId)
                .orElseThrow(() -> new IllegalArgumentException("المرفق غير موجود"));
        requireCanManage(actor, attachment.getAttachableType(), attachment.getAttachableId());
        String fileName = attachment.getFileName();
        String type = attachment.getAttachableType();
        Long parentId = attachment.getAttachableId();
        Asset asset = relatedAsset(type, parentId);
        storage.delete(attachment.getStoragePath());
        attachments.delete(attachment);
        if (asset != null) {
            history.record(asset, actor, "ATTACHMENT_DELETED",
                    "حذف المرفق «" + fileName + "»", "ATTACHMENT", attachmentId);
        }
        audit.log(actor, "ATTACHMENT_DELETE", "Attachment", attachmentId,
                "حذف مرفق «" + fileName + "» من " + type + " #" + parentId);
    }

    // ---------- التحقق من الملفات (FR-223/224 + NFR-015) ----------

    /** تنظيف اسم الملف: بلا مسارات ولا محارف تحكم ولا نقاط منفردة. */
    static String cleanFileName(String original) {
        if (original == null) {
            return "ملف";
        }
        String base = original.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("\\p{Cntrl}", "").trim();
        if (base.isBlank() || base.equals(".") || base.equals("..")) {
            return "ملف";
        }
        return base;
    }

    /** الامتداد بعد آخر نقطة — صغيراً؛ بلا نقطة أو بلا اسم قبله يُرفض. */
    static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) {
            throw new IllegalArgumentException("الملف بلا امتداد مسموح — أضف امتداداً من الأنواع المسموح بها");
        }
        return fileName.substring(dot + 1).toLowerCase();
    }

    /**
     * البصمة السحرية: الامتداد وحده لا يكفي — ملف تنفيذي أُعيدت تسميته
     * إلى .pdf يُرفض هنا (NFR-015). النصوص تُفحص لغياب البايت الصفري.
     */
    static void validateMagicBytes(String extension, byte[] bytes) {
        boolean ok;
        switch (extension) {
            case "jpg", "jpeg" -> ok = startsWith(bytes, 0xFF, 0xD8, 0xFF);
            case "png" -> ok = startsWith(bytes, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case "gif" -> ok = startsWithText(bytes, "GIF87a") || startsWithText(bytes, "GIF89a");
            case "webp" -> ok = startsWithText(bytes, "RIFF")
                    && bytes.length >= 12 && startsWithTextAt(bytes, 8, "WEBP");
            case "pdf" -> ok = startsWithText(bytes, "%PDF");
            case "zip", "docx", "xlsx" -> ok = startsWith(bytes, 0x50, 0x4B);
            case "doc", "xls" -> ok = startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1);
            case "txt", "csv" -> ok = hasNoNullByte(bytes);
            default -> ok = false;
        }
        if (!ok) {
            throw new IllegalArgumentException("محتوى الملف لا يطابق امتداده — رُفض الملف");
        }
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsWithText(byte[] bytes, String text) {
        return startsWithTextAt(bytes, 0, text);
    }

    private static boolean startsWithTextAt(byte[] bytes, int offset, String text) {
        byte[] prefix = text.getBytes(StandardCharsets.US_ASCII);
        if (bytes.length < offset + prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[offset + i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasNoNullByte(byte[] bytes) {
        int limit = Math.min(bytes.length, 8192);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return false;
            }
        }
        return true;
    }

    /** تنسيق حجم عربي: بايت / ك.ب / م.ب — للرسائل والعرض (المصدر: Attachment). */
    public static String formatSize(long bytes) {
        return Attachment.formatSize(bytes);
    }

    // ---------- مساعدات ----------

    private void requireKnownType(String attachableType) {
        if (attachableType == null || !ATTACHABLE_TYPES.contains(attachableType)) {
            throw new IllegalArgumentException("نوع السجل المرتبط غير معروف: " + attachableType);
        }
    }

    private Asset requireAsset(Long id) {
        return assets.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
    }

    private BorrowingRequest requireBorrowingRequest(Long id) {
        return borrowingRequests.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("طلب الاستعارة غير موجود"));
    }

    private MaintenanceRequest requireMaintenanceRequest(Long id) {
        return maintenanceRequests.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("طلب الصيانة غير موجود"));
    }

    private AssetInspection requireInspection(Long id) {
        return inspections.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("سجل الفحص غير موجود"));
    }

    /** الأصل المرتبط بأي سجل أب — لسجل دورة الحياة (FR-155…168). */
    private Asset relatedAsset(String attachableType, Long attachableId) {
        return switch (attachableType) {
            case TYPE_ASSET -> assets.findById(attachableId).orElse(null);
            case TYPE_BORROWING_REQUEST -> borrowingRequests.findById(attachableId)
                    .map(BorrowingRequest::getAsset).orElse(null);
            case TYPE_MAINTENANCE_REQUEST -> maintenanceRequests.findById(attachableId)
                    .map(MaintenanceRequest::getAsset).orElse(null);
            case TYPE_INSPECTION -> inspections.findById(attachableId)
                    .map(AssetInspection::getAsset).orElse(null);
            default -> null;
        };
    }
}
