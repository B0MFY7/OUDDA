package com.oudda.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

import java.util.List;

/**
 * إعدادات المرفقات (§3.20، FR-223/224 + §3.18 FR-213):
 * الأنواع المسموح بها والحد الأقصى للحجم من الإعدادات — القيم أدناه
 * افتراضية بانتظار اعتمادها في وحدة الإعدادات (الدفعة 5، FR-213)،
 * وتُغيَّر من خصائص التطبيق أو متغيرات البيئة بلا تعديل كود.
 *
 * <p>مسار التخزين من متغير البيئة OUDDA_ATTACHMENTS_DIR؛ إن غاب كان
 * {@code ~/.oudda/attachments}. لا أسرار هنا إطلاقاً (NFR-070).
 */
@Component
@ConfigurationProperties(prefix = "oudda.attachments")
public class AttachmentProperties {

    /** جذر التخزين المحلي — ملفات بلا وصول مباشر من الويب إطلاقاً (FR-228). */
    private String dir;

    /** الحد الأقصى لحجم الملف الواحد — الافتراضي 10 م.ب (FR-224). */
    private DataSize maxSize = DataSize.ofMegabytes(10);

    /** الامتدادات المسموح بها — الافتراضي صور وPDF ومستندات وجداول ونصوص وأرشيف (FR-223). */
    private List<String> allowedExtensions = List.of(
            "jpg", "jpeg", "png", "gif", "webp",
            "pdf", "doc", "docx", "xls", "xlsx", "txt", "csv", "zip");

    public String getDir() {
        if (dir == null || dir.isBlank()) {
            return System.getProperty("user.home") + "/.oudda/attachments";
        }
        return dir;
    }

    public void setDir(String dir) {
        this.dir = dir;
    }

    public DataSize getMaxSize() {
        return maxSize;
    }

    public void setMaxSize(DataSize maxSize) {
        this.maxSize = maxSize;
    }

    public List<String> getAllowedExtensions() {
        return allowedExtensions;
    }

    public void setAllowedExtensions(List<String> allowedExtensions) {
        this.allowedExtensions = allowedExtensions;
    }
}
