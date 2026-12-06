package com.oudda;

import com.oudda.config.PermissionCatalog;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * كتالوج الصلاحيات — §2.6: 13 مجموعة و81 رمزاً بالضبط، و8 أدوار.
 * أي تغيير في العدد هنا يعني انحرافاً عن SRS أو عن البذرة المرجعية.
 */
class PermissionCatalogTest {

    @Test
    void eightRoles() {
        assertEquals(8, PermissionCatalog.ROLES.size());
        assertTrue(PermissionCatalog.ROLES.contains("مدير النظام"));
        assertTrue(PermissionCatalog.ROLES.contains("مسؤول الاعتماد"));
        assertTrue(PermissionCatalog.ROLES.contains("المراجع"));
    }

    @Test
    void eightyOnePermissionsNoDuplicates() {
        assertEquals(81, PermissionCatalog.PERMISSIONS.size());
        assertEquals(81, new HashSet<>(PermissionCatalog.PERMISSIONS).size());
    }

    @Test
    void keyPermissionsExist() {
        assertTrue(PermissionCatalog.PERMISSIONS.contains("ASSET_VIEW"));
        assertTrue(PermissionCatalog.PERMISSIONS.contains("BORROWING_APPROVE"));
        assertTrue(PermissionCatalog.PERMISSIONS.contains("QR_GENERATE"));
        assertTrue(PermissionCatalog.PERMISSIONS.contains("REPORTFINANCIALVIEW"));
        assertTrue(PermissionCatalog.PERMISSIONS.contains("SYSTEMBACKUPMANAGE"));
    }

    @Test
    void approverGetsSevenByDefault() {
        assertEquals(8, PermissionCatalog.APPROVER_PERMISSIONS.size());
        assertTrue(PermissionCatalog.APPROVER_PERMISSIONS.contains("BORROWING_APPROVE"));
    }

    @Test
    void defaultRolePermissionsAreKnownCodesWithoutDuplicates() {
        // كل قائمة افتراضية: رموز من الـ81 فقط، بلا تكرار.
        for (var entry : PermissionCatalog.DEFAULT_ROLE_PERMISSIONS.entrySet()) {
            assertEquals(new HashSet<>(entry.getValue()).size(), entry.getValue().size(),
                    "تكرار في صلاحيات " + entry.getKey());
            for (String code : entry.getValue()) {
                assertTrue(PermissionCatalog.PERMISSIONS.contains(code),
                        "رمز غير معروف في " + entry.getKey() + ": " + code);
            }
        }
    }

    @Test
    void defaultRolePermissionCounts() {
        assertEquals(55, PermissionCatalog.ORG_MANAGER_PERMISSIONS.size());
        assertEquals(40, PermissionCatalog.ASSET_MANAGER_PERMISSIONS.size());
        assertEquals(20, PermissionCatalog.STOREKEEPER_PERMISSIONS.size());
        assertEquals(8, PermissionCatalog.APPROVER_PERMISSIONS.size());
        assertEquals(17, PermissionCatalog.TECHNICIAN_PERMISSIONS.size());
        assertEquals(11, PermissionCatalog.EMPLOYEE_PERMISSIONS.size());
        assertEquals(17, PermissionCatalog.AUDITOR_PERMISSIONS.size());
    }

    @Test
    void permissionGroupsCoverAllEightyOneExactlyOnce() {
        // مجموعات §2.6 الـ13 تغطي الـ81 رمزاً مرة واحدة بالضبط.
        assertEquals(13, PermissionCatalog.PERMISSION_GROUPS.size());
        var all = new HashSet<String>();
        for (var group : PermissionCatalog.PERMISSION_GROUPS) {
            for (String code : group.getValue()) {
                assertTrue(all.add(code), "رمز مكرر بين المجموعات: " + code);
            }
        }
        assertEquals(81, all.size());
        assertEquals(new HashSet<>(PermissionCatalog.PERMISSIONS), all);
    }
}
