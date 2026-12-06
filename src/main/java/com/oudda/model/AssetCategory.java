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
 * تصنيف الأصول — DR-004.
 * التصنيف الأب (parent) اختياري: الهرمية تُدعم إن اعتُمدت (§5.13-4 — غير محسومة، فالأب قابل لـNULL).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "asset_categories")
@SQLDelete(sql = "UPDATE asset_categories SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class AssetCategory extends BaseEntity {

    @Column(name = "name", nullable = false, unique = true, length = 150)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private AssetCategory parent;

    @Column(name = "status", length = 30)
    private String status = "active";

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
}
