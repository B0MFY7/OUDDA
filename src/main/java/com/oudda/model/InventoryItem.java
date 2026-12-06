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
 * بند الجرد — نتيجة مطابقة أصل واحد داخل عملية جرد (DR-028، DR-066):
 * موجود / غير موجود (مفقود) / مكتشف غير مسجّل — مع حفظ الفروقات.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "asset_inventory_items")
@SQLDelete(sql = "UPDATE asset_inventory_items SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class InventoryItem extends BaseEntity {

    public enum InventoryResult {
        FOUND, MISSING, DISCOVERED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inventory_id", nullable = false)
    private Inventory inventory;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "asset_id")
    private Asset asset;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 30)
    private InventoryResult result;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
}
