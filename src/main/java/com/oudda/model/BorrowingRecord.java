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
 * سجل الاستعارة (التسليم/الإرجاع) — DR-007 (§3.10–§3.11، FR-103…124).
 * الطلب المرتبط «إن وجد» (DR-007) — فالاستعارة المباشرة بلا طلب مسموحة نموذجياً.
 * حالة «متأخر» (OVERDUE) مشتقة من تجاوز due_at وليست حالة أصيلة — تُحسب عند القراءة
 * مستقبلاً (الدفعة 2)؛ العمود يحتفظ بالقيم المخزنة لمطابقة جداول Supabase الحالية.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "borrowing_records")
@SQLDelete(sql = "UPDATE borrowing_records SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class BorrowingRecord extends BaseEntity {

    public enum RecordStatus {
        ACTIVE, RETURNED, OVERDUE
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id", unique = true)
    private BorrowingRequest request;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "borrower_id", nullable = false)
    private User borrower;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "issued_by")
    private User issuedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "received_by")
    private User receivedBy;

    @Column(name = "borrowed_at")
    private LocalDateTime borrowedAt;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Column(name = "returned_at")
    private LocalDateTime returnedAt;

    @Column(name = "checkout_condition", length = 50)
    private String checkoutCondition;

    @Column(name = "return_condition", length = 50)
    private String returnCondition;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private RecordStatus status = RecordStatus.ACTIVE;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    /** «متأخر» مشتقة: إعارة نشطة تجاوزت موعد إرجاعها (SRS §1.6 — بلا تخزين أصيل). */
    public boolean isOverdue() {
        return status == RecordStatus.ACTIVE && dueAt != null && LocalDateTime.now().isAfter(dueAt);
    }

    public String getStatusLabel() {
        return switch (status) {
            case ACTIVE -> "نشطة";
            case RETURNED -> "مُرجَعة";
            case OVERDUE -> "متأخرة";
        };
    }

    /**
     * نتيجة الإرجاع (FR-120): سليم / مع ملاحظات / مع تلف / نقص ملحقات /
     * يحتاج فحصاً فنياً — تُخزَّن رمزاً إنجليزياً في return_condition.
     */
    public String getReturnConditionLabel() {
        if (returnCondition == null) {
            return "—";
        }
        return switch (returnCondition) {
            case "GOOD" -> "إرجاع سليم";
            case "WITH_NOTES" -> "إرجاع مع ملاحظات";
            case "DAMAGED" -> "إرجاع مع تلف";
            case "MISSING_ACCESSORIES" -> "إرجاع مع نقص في الملحقات";
            case "NEEDS_INSPECTION" -> "يحتاج إلى فحص فني";
            default -> returnCondition;
        };
    }
}
