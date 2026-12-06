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

/**
 * ملاحظة تدقيق — §2.3 ROLE-08 و§3.16 (AUDITNOTECREATE)، الدفعة 6:
 * المراجع يوثّق ملاحظاته ونتائج تدقيقه على سجل تدقيق أو على كيان
 * (أصل/طلب/بلاغ) — بلا تعديل للسجل نفسه إطلاقاً (FR-190: حماية
 * سجلات التدقيق من التعديل/الحذف؛ الملاحظة سجل إلحاقي جديد لا تعديل).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "audit_notes")
public class AuditNote extends BaseEntity {

    /** سجل التدقيق المُعلَّق عليه — اختياري (قد تكون الملاحظة على كيان مباشرة). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "activity_log_id")
    private ActivityLog activityLog;

    @Column(name = "entity_type", length = 100)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(name = "note", nullable = false, columnDefinition = "TEXT")
    private String note;
}
