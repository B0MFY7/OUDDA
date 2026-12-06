package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * إعدادات النظام — DR-016 (§3.18، FR-208…215) — جدول جديد لم يكن في ملفات SQL القديمة.
 * مفتاح/قيمة: اسم النظام، اللغة، المنطقة الزمنية، سياسات الاستعارة، إعدادات QR، الإشعارات…
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "system_settings")
public class SystemSetting extends BaseEntity {

    @Column(name = "setting_key", nullable = false, unique = true, length = 150)
    private String key;

    @Column(name = "setting_value", columnDefinition = "TEXT")
    private String value;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;
}
