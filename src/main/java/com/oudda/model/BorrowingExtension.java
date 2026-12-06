package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * طلب تمديد إعارة — FR-100 في نص SRS (الدفعة 2، ترحيل V2).
 * التمديد يخص الإعارة الفعلية (سجل الإعارة النشط) لا طلب الاستعارة،
 * ويخضع للموافقة «عند اشتراط ذلك» — وهنا يشترط دائماً: يقرره حامل
 * BORROWING_APPROVE (مسؤول الاعتماد / مدير المؤسسة). عند الموافقة
 * يُحدَّث موعد الإرجاع المتوقع (due_at) في سجل الإعارة، ويُوثَّق
 * الطلب والقرار في سجل دورة حياة الأصل وسجل التدقيق.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "borrowing_extensions")
@SQLDelete(sql = "UPDATE borrowing_extensions SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class BorrowingExtension extends BaseEntity {

    public enum ExtensionStatus {
        PENDING, APPROVED, REJECTED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "borrowing_record_id", nullable = false)
    private BorrowingRecord borrowingRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by")
    private User requestedBy;

    /** موعد الإرجاع الجديد المطلوب (يُحوَّل إلى نهاية اليوم عند التطبيق). */
    @Column(name = "requested_due_at", nullable = false)
    private LocalDateTime requestedDueAt;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ExtensionStatus status = ExtensionStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public String getStatusLabel() {
        return switch (status) {
            case PENDING -> "معلّق";
            case APPROVED -> "معتمد";
            case REJECTED -> "مرفوض";
        };
    }
}
