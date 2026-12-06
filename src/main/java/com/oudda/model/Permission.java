package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * الصلاحية — DR-002 (§2.6: 13 مجموعة و81 رمزاً).
 * الأسماء حرفياً من AccessControlSeeder في مستودع Laravel المرجعي
 * (مثال: ASSET_VIEW ،BORROWING_APPROVE ،QR_GENERATE) — البذرة تزرع الـ81 كاملة.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "permissions")
public class Permission extends BaseEntity {

    @Column(name = "name", nullable = false, unique = true, length = 100)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    public Permission(String name) {
        this.name = name;
    }
}
