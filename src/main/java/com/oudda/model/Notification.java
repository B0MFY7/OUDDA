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

import java.time.LocalDateTime;

/**
 * الإشعار — DR-012 (§3.15، FR-169…181).
 * الأحداث السبعة: طلب جديد، نتيجة طلب، قرب موعد إرجاع، تأخر، بلاغ عطل، إسناد صيانة، تحديث صيانة.
 * القنوات الخارجية (بريد/SMS) مؤجلة بقرار (§5.12) — الإشعار هنا داخل النظام فقط.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "notifications")
public class Notification extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "type", length = 100)
    private String type;

    /** بيانات إضافية (JSON نصاً). */
    @Column(name = "data", columnDefinition = "TEXT")
    private String data;

    /** مرجع العملية المرتبطة — نوع + معرّف. */
    @Column(name = "related_type", length = 100)
    private String relatedType;

    @Column(name = "related_id")
    private Long relatedId;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    public boolean isRead() {
        return readAt != null;
    }
}
