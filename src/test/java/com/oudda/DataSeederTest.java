package com.oudda;

import com.oudda.config.PermissionCatalog;
import com.oudda.model.Role;
import com.oudda.repository.PermissionRepository;
import com.oudda.repository.RoleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * البذرة تعمل عند الإقلاع: 8 أدوار + 81 صلاحية؛ الصلاحيات الافتراضية
 * للأدوار السبعة (عدا مدير النظام: الكل) من مصفوفة §2.5 + تفصيل §2.3
 * (الدفعة 1 — د-6؛ المرجع الدقيق لكل مجموعة في BATCH1-REPORT.md §2).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DataSeederTest {

    @Autowired
    private RoleRepository roles;

    @Autowired
    private PermissionRepository permissions;

    @Test
    void seedsEightRolesAndEightyOnePermissions() {
        assertEquals(8, roles.count());
        assertEquals(81, permissions.count());
    }

    @Test
    void adminHasAllPermissions() {
        Role admin = roles.findByName("مدير النظام").orElseThrow();
        assertEquals(81, admin.getPermissions().size());
    }

    @Test
    void approverHasEightPermissions() {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        assertEquals(8, approver.getPermissions().size());
        assertTrue(approver.getPermissions().stream()
                .anyMatch(p -> p.getName().equals("BORROWING_APPROVE")));
        assertTrue(approver.getPermissions().stream()
                .anyMatch(p -> p.getName().equals("REPORTDASHBOARDVIEW")));
    }

    @Test
    void defaultRolePermissionsMatchCatalog() {
        // مدير المؤسسة 55، مدير الأصول 40، أمين المستودع 20، فني الصيانة 17،
        // الموظف/المستعير 11، المراجع 17 — مطابقة لقوائم PermissionCatalog حرفياً
        // (الدفعة 2: + BORROWING_EXTEND لأربعة أدوار — FR-100).
        for (Map.Entry<String, java.util.List<String>> entry
                : PermissionCatalog.DEFAULT_ROLE_PERMISSIONS.entrySet()) {
            Role role = roles.findByName(entry.getKey()).orElseThrow();
            assertEquals(entry.getValue().size(), role.getPermissions().size(),
                    "الدور " + entry.getKey());
            for (String code : entry.getValue()) {
                assertTrue(role.getPermissions().stream().anyMatch(p -> p.getName().equals(code)),
                        "الدور " + entry.getKey() + " يفتقد " + code);
            }
        }
    }

    @Test
    void everyRoleHasDashboardAccess() {
        // FR-028: كل دور يرى لوحة تحكم مناسبة له — فكل الأدوار الثمانية
        // تملك REPORTDASHBOARDVIEW افتراضياً.
        for (String name : PermissionCatalog.ROLES) {
            Role role = roles.findByName(name).orElseThrow();
            assertTrue(role.getPermissions().stream()
                            .anyMatch(p -> p.getName().equals("REPORTDASHBOARDVIEW")),
                    "الدور " + name + " بلا لوحة تحكم");
        }
    }
}
