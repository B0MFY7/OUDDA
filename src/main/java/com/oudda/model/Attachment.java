package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;

/**
 * المرفق — DR-014 (§3.20، FR-222…228) — جدول جديد لم يكن في ملفات SQL القديمة.
 * ربط متعدد الأشكال: نوع السجل المرتبط + معرّفه (أصل / طلب استعارة / فحص / صيانة / جرد).
 * بيانات الملف مفصولة عن محتواه (DR-044): هنا البيانات الوصفية فقط؛ المحتوى في مسار التخزين.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "attachments")
@SQLDelete(sql = "UPDATE attachments SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class Attachment extends BaseEntity {

    @Column(name = "attachable_type", nullable = false, length = 100)
    private String attachableType;

    @Column(name = "attachable_id", nullable = false)
    private Long attachableId;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_type", length = 100)
    private String fileType;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "storage_path", length = 500)
    private String storagePath;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by")
    private User uploadedBy;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    /** حجم الملف بصيغة مقروءة — يعرضه القالب (FR-225). */
    public String getSizeLabel() {
        return formatSize(fileSize == null ? 0L : fileSize);
    }

    /** هل الملف صورة (يُعرض كصورة مصغرة، FR-054). */
    public boolean isImage() {
        return fileType != null && fileType.startsWith("image/");
    }

    /** هل يُعرض داخل المتصفح (صور وPDF) — FR-225. */
    public boolean isInlineViewable() {
        return isImage() || "application/pdf".equals(fileType);
    }

    /** تنسيق حجم بالبايت إلى صيغة مقروءة (بايت/ك.ب/م.ب). */
    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " بايت";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f ك.ب", bytes / 1024.0);
        }
        return String.format("%.1f م.ب", bytes / (1024.0 * 1024.0));
    }
}
