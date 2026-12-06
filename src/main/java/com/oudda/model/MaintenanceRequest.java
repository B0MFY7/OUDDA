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
 * طلب الصيانة / بلاغ العطل — DR-009 (§3.13، FR-134…154).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "maintenance_requests")
@SQLDelete(sql = "UPDATE maintenance_requests SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class MaintenanceRequest extends BaseEntity {

    public enum Priority {
        LOW, MEDIUM, HIGH, URGENT
    }

    public enum MaintenanceStatus {
        OPEN, ASSIGNED, IN_PROGRESS, COMPLETED, REJECTED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_by")
    private User reportedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_to")
    private User assignedTo;

    @Column(name = "title", length = 255)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "issue_type", length = 100)
    private String issueType;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", length = 20)
    private Priority priority = Priority.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private MaintenanceStatus status = MaintenanceStatus.OPEN;

    @Column(name = "reported_at")
    private LocalDateTime reportedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** مراجعة نتيجة الصيانة (FR-151) — ترحيل V2. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_notes", columnDefinition = "TEXT")
    private String reviewNotes;

    public enum ReviewOutcome {
        APPROVED, REJECTED
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "review_outcome", length = 20)
    private ReviewOutcome reviewOutcome;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public String getStatusLabel() {
        return switch (status) {
            case OPEN -> "مفتوح";
            case ASSIGNED -> "مسند";
            case IN_PROGRESS -> "قيد التنفيذ";
            case COMPLETED -> "مكتمل";
            case REJECTED -> "مرفوض";
        };
    }

    public String getPriorityLabel() {
        return switch (priority) {
            case LOW -> "منخفضة";
            case MEDIUM -> "متوسطة";
            case HIGH -> "عالية";
            case URGENT -> "عاجلة";
        };
    }
}
