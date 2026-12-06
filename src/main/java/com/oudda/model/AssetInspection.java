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
 * سجل الفحص — DR-008 (§3.12، FR-125…133).
 * النوع: قبل التسليم / عند الإرجاع / دوري / بعد الصيانة / بسبب بلاغ عطل.
 * الربط بعملية: استعارة (إن وجدت) أو طلب صيانة (إن وجد) — لا رابط إجباري واحد.
 * الدفعة 2 (ترحيل V2): نتيجة الفحص (FR-130: سليم / سليم مع ملاحظات /
 * يحتاج صيانة / غير صالح / يحتاج فحصاً إضافياً) وحالة سير العمل
 * (مسودة → مقدَّم → مراجَع) ومراجِعها — لم تكن في الكيان ولا في V1.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "asset_inspections")
@SQLDelete(sql = "UPDATE asset_inspections SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class AssetInspection extends BaseEntity {

    public enum InspectionType {
        CHECKOUT, RETURN, ROUTINE, POST_MAINTENANCE, DAMAGE
    }

    /** نتيجة الفحص (FR-130) — إلزامية عند الإنشاء. */
    public enum InspectionResult {
        GOOD, GOOD_WITH_NOTES, NEEDS_MAINTENANCE, NOT_SUITABLE, NEEDS_FURTHER_INSPECTION
    }

    /** سير عمل الفحص: مسودة (قابلة للتعديل) → مقدَّمة → مراجَعة (نهائية). */
    public enum InspectionStatus {
        DRAFT, SUBMITTED, REVIEWED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inspected_by")
    private User inspectedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "borrowing_record_id")
    private BorrowingRecord borrowingRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "maintenance_request_id")
    private MaintenanceRequest maintenanceRequest;

    @Enumerated(EnumType.STRING)
    @Column(name = "inspection_type", length = 30)
    private InspectionType inspectionType = InspectionType.ROUTINE;

    @Column(name = "condition_status", length = 30)
    private String conditionStatus;

    /** نتيجة الفحص (FR-130) — ترحيل V2. */
    @Enumerated(EnumType.STRING)
    @Column(name = "result", length = 30)
    private InspectionResult result;

    /** حالة سير العمل (FR-127/133) — ترحيل V2. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private InspectionStatus status = InspectionStatus.DRAFT;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_notes", columnDefinition = "TEXT")
    private String reviewNotes;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "inspected_at")
    private LocalDateTime inspectedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public String getTypeLabel() {
        return switch (inspectionType) {
            case CHECKOUT -> "قبل التسليم";
            case RETURN -> "عند الإرجاع";
            case ROUTINE -> "دوري";
            case POST_MAINTENANCE -> "بعد الصيانة";
            case DAMAGE -> "بسبب بلاغ عطل";
        };
    }

    public String getResultLabel() {
        if (result == null) {
            return "—";
        }
        return switch (result) {
            case GOOD -> "سليم";
            case GOOD_WITH_NOTES -> "سليم مع ملاحظات";
            case NEEDS_MAINTENANCE -> "يحتاج إلى صيانة";
            case NOT_SUITABLE -> "غير صالح للاستخدام";
            case NEEDS_FURTHER_INSPECTION -> "يحتاج إلى فحص إضافي";
        };
    }

    public String getStatusLabel() {
        return switch (status) {
            case DRAFT -> "مسودة";
            case SUBMITTED -> "مقدَّم";
            case REVIEWED -> "مراجَع";
        };
    }
}
