package com.oudda.config;

import com.oudda.model.Permission;
import com.oudda.model.Role;
import com.oudda.model.SystemSetting;
import com.oudda.repository.PermissionRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.SystemSettingRepository;
import com.oudda.service.SettingsService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * بذرة الأدوار والصلاحيات — مطابقة لـAccessControlSeeder في مستودع Laravel المرجعي:
 * الأدوار الثمانية + الصلاحيات الـ81.
 *
 * <p>الصلاحيات الافتراضية (الدفعة 1 — د-6، من مصفوفة §2.5 + تفصيل §2.3،
 * والمرجع الدقيق لكل مجموعة في BATCH1-REPORT.md §2):
 * مدير النظام كل الـ81، ومدير المؤسسة 54، ومدير الأصول 39، وأمين المستودع 20،
 * ومسؤول الاعتماد 7، وفني الصيانة 17، والموظف/المستعير 10، والمراجع 17.
 *
 * <p>البذرة idempotent وإضافية فقط: تضيف الصلاحيات الافتراضية الناقصة ولا تحذف
 * أبداً صلاحية منحها المدير يدوياً (FR-019) — فإلغاء صلاحية افتراضية من
 * الواجهة يبقى ملغياً بعد إعادة الإقلاع.
 */
@Component
@Order(1)
public class DataSeeder implements CommandLineRunner {

    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final SystemSettingRepository settings;

    public DataSeeder(RoleRepository roles, PermissionRepository permissions,
                      SystemSettingRepository settings) {
        this.roles = roles;
        this.permissions = permissions;
        this.settings = settings;
    }

    @Override
    @Transactional
    public void run(String... args) {
        for (String roleName : PermissionCatalog.ROLES) {
            roles.findByName(roleName).orElseGet(() -> roles.save(new Role(roleName)));
        }
        for (String permissionName : PermissionCatalog.PERMISSIONS) {
            permissions.findByName(permissionName)
                    .orElseGet(() -> permissions.save(new Permission(permissionName)));
        }

        grantDefaults("مدير النظام", PermissionCatalog.ADMIN_PERMISSIONS);
        for (var entry : PermissionCatalog.DEFAULT_ROLE_PERMISSIONS.entrySet()) {
            grantDefaults(entry.getKey(), entry.getValue());
        }

        // القيم الافتراضية للإعدادات (الدفعة 5، FR-208…215): تُزرع الناقصة
        // فقط — ولا تُستبدل قيمة غيّرها المدير أبداً.
        SettingsService.DEFAULTS.forEach((key, value) -> settings.findByKey(key)
                .orElseGet(() -> {
                    SystemSetting setting = new SystemSetting();
                    setting.setKey(key);
                    setting.setValue(value);
                    setting.setDescription(SettingsService.LABELS.getOrDefault(key, key));
                    return settings.save(setting);
                }));
    }

    /** يضيف الصلاحيات الافتراضية الناقصة للدور — بلا حذف لأي صلاحية قائمة. */
    private void grantDefaults(String roleName, List<String> permissionNames) {
        Role role = roles.findByName(roleName).orElseThrow();
        Set<Permission> wanted = new HashSet<>();
        for (String name : permissionNames) {
            wanted.add(permissions.findByName(name).orElseThrow());
        }
        if (!role.getPermissions().containsAll(wanted)) {
            role.getPermissions().addAll(wanted);
            roles.save(role);
        }
    }
}
