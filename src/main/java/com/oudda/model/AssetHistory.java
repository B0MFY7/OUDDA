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
 * سجل دورة حياة الأصل — DR-011 (§3.14، FR-155…168).
 * سجل إلحاقي: لا حذف منطقي ولا حذف إطلاقاً — حذف السجلات التاريخية ممنوع على الجميع (§2.5).
 * القيم السابقة/الجديدة نص JSON (TEXT في مخطط Java هذا؛ فرق موثق عن jsonb في Supabase).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "asset_history")
public class AssetHistory extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "old_values", columnDefinition = "TEXT")
    private String oldValues;

    @Column(name = "new_values", columnDefinition = "TEXT")
    private String newValues;

    /** مرجع العملية المرتبطة (طلب استعارة / صيانة / جرد …) — نوع + معرّف. */
    @Column(name = "reference_type", length = 100)
    private String referenceType;

    @Column(name = "reference_id")
    private Long referenceId;

    @Column(name = "event_at")
    private LocalDateTime eventAt;
}
