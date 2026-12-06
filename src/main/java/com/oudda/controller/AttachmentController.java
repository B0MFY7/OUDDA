package com.oudda.controller;

import com.oudda.model.Attachment;
import com.oudda.service.AttachmentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.security.Principal;

/**
 * المرفقات والملفات — §3.20 (FR-222…FR-228)، الدفعة 3.
 *
 * <p>لا وصول مباشر للملفات إطلاقاً (FR-228): كل تنزيل/عرض يمر من هنا
 * بعد تحقق الصلاحية على مستوى الخدمة. المسارات:
 * <ul>
 *   <li>POST /attachments — رفع (نموذج multipart من صفحة السجل الأب).</li>
 *   <li>GET /attachments/{id}/download — تنزيل (Content-Disposition: attachment).</li>
 *   <li>GET /attachments/{id}/view — عرض داخل المتصفح للصور وPDF فقط،
 *       وغيرهما يُحوَّل إلى التنزيل (FR-225).</li>
 *   <li>POST /attachments/{id}/delete — حذف منطقي + حذف البايتات (FR-227).</li>
 * </ul>
 * <p>العودة بعد الرفع/الحذف إلى صفحة السجل الأب (returnTo) — وتُقبل
 * المسارات النسبية الداخلية فقط (بلا تحويل خارجي).
 */
@Controller
@RequestMapping("/attachments")
public class AttachmentController {

    private final AttachmentService attachments;

    public AttachmentController(AttachmentService attachments) {
        this.attachments = attachments;
    }

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public String upload(@RequestParam String attachableType,
                         @RequestParam Long attachableId,
                         @RequestParam("file") MultipartFile file,
                         @RequestParam(defaultValue = "/dashboard") String returnTo,
                         Principal principal,
                         RedirectAttributes redirect) {
        try {
            Attachment saved = attachments.upload(
                    principal.getName(), attachableType, attachableId, file);
            redirect.addFlashAttribute("notice",
                    "تم رفع المرفق «" + saved.getFileName() + "» بنجاح");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + safeReturnTo(returnTo);
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> download(@PathVariable Long id, Principal principal) {
        Attachment attachment = attachments.getForAccess(principal.getName(), id);
        byte[] bytes = attachments.bytesFor(principal.getName(), id);
        return fileResponse(attachment, bytes,
                ContentDisposition.attachment()
                        .filename(attachment.getFileName(), StandardCharsets.UTF_8)
                        .build());
    }

    @GetMapping("/{id}/view")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> view(@PathVariable Long id, Principal principal) {
        Attachment attachment = attachments.getForAccess(principal.getName(), id);
        if (!attachments.isInlineViewable(attachment)) {
            return ResponseEntity.status(302)
                    .header(HttpHeaders.LOCATION, "/attachments/" + id + "/download")
                    .build();
        }
        byte[] bytes = attachments.bytesFor(principal.getName(), id);
        return fileResponse(attachment, bytes,
                ContentDisposition.inline()
                        .filename(attachment.getFileName(), StandardCharsets.UTF_8)
                        .build());
    }

    @PostMapping("/{id}/delete")
    @PreAuthorize("isAuthenticated()")
    public String delete(@PathVariable Long id,
                         @RequestParam(defaultValue = "/dashboard") String returnTo,
                         Principal principal,
                         RedirectAttributes redirect) {
        try {
            attachments.delete(principal.getName(), id);
            redirect.addFlashAttribute("notice", "تم حذف المرفق");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + safeReturnTo(returnTo);
    }

    /**
     * تجاوز حد الرفع على مستوى Spring (قبل وصول المتحكم): عودة إلى
     * الصفحة السابقة برسالة واضحة بدل صفحة خطأ عامة.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String handleTooLarge(HttpServletRequest request, RedirectAttributes redirect) {
        redirect.addFlashAttribute("error",
                "حجم الملف يتجاوز الحد الأقصى المسموح به — اختر ملفاً أصغر");
        String referer = request.getHeader("Referer");
        return "redirect:" + safeReturnTo(referer);
    }

    /**
     * رفض وصول في مساري التنزيل/العرض (بلا صلاحية أو مرفق غير موجود):
     * عودة إلى لوحة التحكم برسالة عامة — بلا كشف وجود المرفق من عدمه.
     * (مسارا الرفع/الحذف يلتقطان الخطأ بأنفسهما برسالة الخدمة.)
     */
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public String handleAccessDenied(RedirectAttributes redirect) {
        redirect.addFlashAttribute("error",
                "لا تملك صلاحية الوصول إلى هذا المرفق أو أنه غير موجود");
        return "redirect:/dashboard";
    }

    private ResponseEntity<Resource> fileResponse(Attachment attachment, byte[] bytes,
                                                  ContentDisposition disposition) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentLength(bytes.length)
                .contentType(MediaType.parseMediaType(attachment.getFileType()))
                .body(new ByteArrayResource(bytes));
    }

    /**
     * مسار عودة آمن: نسبي داخلي فقط (يبدأ بـ/ ولا يبدأ بـ//)؛
     * غير ذلك يُعاد إلى لوحة التحكم — بلا تحويل خارجي إطلاقاً.
     */
    static String safeReturnTo(String returnTo) {
        if (returnTo == null || returnTo.isBlank()
                || !returnTo.startsWith("/") || returnTo.startsWith("//")) {
            return "/dashboard";
        }
        return returnTo;
    }
}
