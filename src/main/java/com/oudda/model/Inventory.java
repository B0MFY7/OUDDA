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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * عملية الجرد — DR-015 (جديد لم يكن في ملفات SQL القديمة؛ فجوة SRS الداخلية ف-1:
 * الجرد كيان واختبارات AT-082…087 بلا وحدة FR مستقلة — البناء هنا يتبع الكيان والاختبارات).
 * اعتماد نتائج الجرد خطوة منفصلة بصلاحيات اعتماد قبل تثبيت النتائج النهائية (AT-087).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "asset_inventories")
@SQLDelete(sql = "UPDATE asset_inventories SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class Inventory extends BaseEntity {

    public enum InventoryStatus {
        DRAFT, IN_PROGRESS, COMPLETED, APPROVED
    }

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id")
    private AssetLocation location;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_id")
    private User responsible;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private InventoryStatus status = InventoryStatus.DRAFT;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    /** نتائج الجرد وملخص الفروقات (نص/JSON). */
    @Column(name = "results", columnDefinition = "TEXT")
    private String results;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
}
