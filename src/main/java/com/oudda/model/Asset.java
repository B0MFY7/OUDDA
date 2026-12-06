package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * الأصل — DR-003 (جوهر النظام).
 * الهوية الفريدة: asset_tag إلزامي فريد + serial_number فريد + qr_code فريد.
 * الحالة التشغيلية (status) مميزة عن الحالة الشرطية (conditionStatus)؛
 * قيمة DAMAGED في العمودين تداخل موثق في SRS نفسه (ف-4) — يُحدَّثان معاً عند التلف.
 * العملة (currency) عمود قابل لـNULL بلا قيمة افتراضية: العملة غير معتمدة بعد (§5.13-9).
 * الحذف المنطقي (DR-039)؛ ومنع حذف أصل مرتبط بسجلات تشغيلية (FR-062).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "assets")
@SQLDelete(sql = "UPDATE assets SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class Asset extends BaseEntity {

    /** الحالة التشغيلية: متاح، مستعار، تحت الصيانة، تالف، خارج الخدمة. */
    public enum AssetStatus {
        AVAILABLE, BORROWED, MAINTENANCE, DAMAGED, RETIRED
    }

    /** الحالة الشرطية (المادية): ممتاز، جيد، مقبول، ضعيف، تالف. */
    public enum ConditionStatus {
        EXCELLENT, GOOD, FAIR, POOR, DAMAGED
    }

    @NotBlank(message = "المعرف الفريد إلزامي")
    @Column(name = "asset_tag", nullable = false, unique = true, length = 100)
    private String assetTag;

    @NotBlank(message = "اسم الأصل إلزامي")
    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "serial_number", unique = true, length = 150)
    private String serialNumber;

    @Column(name = "model", length = 150)
    private String model;

    @Column(name = "manufacturer", length = 150)
    private String manufacturer;

    @Column(name = "purchase_date")
    private LocalDate purchaseDate;

    @Column(name = "purchase_cost", precision = 12, scale = 2)
    private BigDecimal purchaseCost;

    /** عملة القيمة (DR-042) — بلا قيمة افتراضية حتى اعتماد العملة. */
    @Column(name = "currency", length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private AssetStatus status = AssetStatus.AVAILABLE;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_status", length = 30)
    private ConditionStatus conditionStatus = ConditionStatus.GOOD;

    /** رمز QR الفريد — نص الحمولة/المعرّف، لا ملف صورة (DR-031). */
    @Column(name = "qr_code", unique = true, length = 255)
    private String qrCode;

    @NotNull(message = "التصنيف إلزامي")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private AssetCategory category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id")
    private AssetLocation location;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    /** مسار صورة الأصل «عند توفرها» (DR-003) — يُخزَّن عبر جدول المرفقات مستقبلاً؛ هذا العمود مرجع سريع. */
    @Column(name = "image_path", length = 500)
    private String imagePath;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
}
