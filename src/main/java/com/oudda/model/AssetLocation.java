package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;

/**
 * موقع الأصول — DR-005 (مبنى/فرع، غرفة، حالة).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "asset_locations")
@SQLDelete(sql = "UPDATE asset_locations SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class AssetLocation extends BaseEntity {

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "building", length = 150)
    private String building;

    @Column(name = "floor", length = 100)
    private String floor;

    @Column(name = "room", length = 100)
    private String room;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "status", length = 30)
    private String status = "active";

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
}
