package com.oudda;

import com.oudda.model.Role;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import com.oudda.service.AdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * قواعد إدارة المستخدمين والأدوار (FR-015…FR-027، UR-001…018):
 * إسناد/إلغاء، تعارض الأدوار، حماية الحذف (دور مسند / النفس / آخر مدير نظام)،
 * إعادة تعيين كلمة السر، تغيير كلمة السر، وتسجيل العمليات في التدقيق (FR-025).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AdminServiceTest {

    @Autowired
    private AdminService admin;

    @Autowired
    private UserRepository users;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private ActivityLogRepository activityLogs;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User bootstrapAdmin;
    private User secondAdmin;
    private User employee;

    @BeforeEach
    void setUp() {
        bootstrapAdmin = admin.loadUserByEmail("admin@oudda.local");
        secondAdmin = admin.createUser("مدير ثانٍ", "admin2@oudda.local", null,
                "AdminPass123", User.AccountStatus.ACTIVE, bootstrapAdmin);
        admin.assignRole(secondAdmin.getId(),
                roles.findByName("مدير النظام").orElseThrow().getId(), bootstrapAdmin);
        employee = admin.createUser("موظف اختبار", "employee@oudda.local", null,
                "Employee123", User.AccountStatus.ACTIVE, bootstrapAdmin);
    }

    @Test
    void bootstrapAdminExistsWithAdminRole() {
        assertTrue(admin.hasRole(bootstrapAdmin, "مدير النظام"));
        assertTrue(bootstrapAdmin.hasPermission("ACCOUNT_CREATE"));
    }

    @Test
    void assignRoleGrantsItsPermissionsImmediately() {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        admin.assignRole(employee.getId(), approver.getId(), bootstrapAdmin);
        User reloaded = admin.loadUser(employee.getId());
        assertTrue(reloaded.hasPermission("BORROWING_APPROVE"));
        assertTrue(reloaded.hasPermission("REPORTDASHBOARDVIEW"));
    }

    @Test
    void assignSameRoleTwiceIsRejected() {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        admin.assignRole(employee.getId(), approver.getId(), bootstrapAdmin);
        assertThrows(IllegalArgumentException.class,
                () -> admin.assignRole(employee.getId(), approver.getId(), bootstrapAdmin));
    }

    @Test
    void auditorConflictsWithOperationalRoles() {
        Role auditor = roles.findByName("المراجع").orElseThrow();
        Role assetManager = roles.findByName("مدير الأصول").orElseThrow();
        admin.assignRole(employee.getId(), auditor.getId(), bootstrapAdmin);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> admin.assignRole(employee.getId(), assetManager.getId(), bootstrapAdmin));
        assertTrue(ex.getMessage().contains("تعارض"));

        User other = admin.createUser("موظف آخر", "other@oudda.local", null,
                "OtherPass123", User.AccountStatus.ACTIVE, bootstrapAdmin);
        admin.assignRole(other.getId(), assetManager.getId(), bootstrapAdmin);
        assertThrows(IllegalStateException.class,
                () -> admin.assignRole(other.getId(), auditor.getId(), bootstrapAdmin));
    }

    @Test
    void onlyExistingAdminCanGrantAdminRole() {
        Role adminRole = roles.findByName("مدير النظام").orElseThrow();
        User plain = admin.createUser("بلا صلاحيات", "plain@oudda.local", null,
                "PlainPass123", User.AccountStatus.ACTIVE, bootstrapAdmin);
        assertThrows(IllegalStateException.class,
                () -> admin.assignRole(employee.getId(), adminRole.getId(), plain));
    }

    @Test
    void revokeRoleUpdatesEffectivePermissions() {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        admin.assignRole(employee.getId(), approver.getId(), bootstrapAdmin);
        admin.revokeRole(employee.getId(), approver.getId(), bootstrapAdmin);
        assertFalse(admin.loadUser(employee.getId()).hasPermission("BORROWING_APPROVE"));
    }

    @Test
    void cannotRevokeAdminRoleFromLastAdmin() {
        // مديران الآن؛ إلغاء دور المدير عن أحدهما مسموح، وعن الأخير ممنوع.
        Role adminRole = roles.findByName("مدير النظام").orElseThrow();
        admin.revokeRole(secondAdmin.getId(), adminRole.getId(), bootstrapAdmin);
        assertThrows(IllegalStateException.class,
                () -> admin.revokeRole(bootstrapAdmin.getId(), adminRole.getId(), bootstrapAdmin));
    }

    @Test
    void cannotDeleteSelfOrLastAdmin() {
        assertThrows(IllegalStateException.class,
                () -> admin.deleteUser(bootstrapAdmin.getId(), bootstrapAdmin));
        // حذف المدير الثاني مسموح (بقي مدير واحد)؛ وحذف الأخير ممنوع.
        admin.deleteUser(secondAdmin.getId(), bootstrapAdmin);
        assertThrows(IllegalStateException.class,
                () -> admin.deleteUser(bootstrapAdmin.getId(), bootstrapAdmin));
    }

    @Test
    void deleteUserIsSoftDeleteAndKeepsRecords() {
        long before = activityLogs.count();
        admin.deleteUser(employee.getId(), bootstrapAdmin);
        assertTrue(users.findById(employee.getId()).isEmpty());
        assertTrue(activityLogs.count() > before);
    }

    @Test
    void cannotDeleteAssignedRole() {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        admin.assignRole(employee.getId(), approver.getId(), bootstrapAdmin);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> admin.deleteRole(approver.getId(), bootstrapAdmin));
        assertTrue(ex.getMessage().contains("مسند"));
        admin.revokeRole(employee.getId(), approver.getId(), bootstrapAdmin);
        // الدور المزروع لا يُحذف حتى بعد إلغاء إسناده (دور نظام)؛
        // أما الدور المخصص غير المسند فيُحذف.
        assertThrows(IllegalStateException.class,
                () -> admin.deleteRole(approver.getId(), bootstrapAdmin));
        Role custom = admin.createRole("دور قابل للحذف", null, bootstrapAdmin);
        admin.deleteRole(custom.getId(), bootstrapAdmin);
        assertTrue(roles.findById(custom.getId()).isEmpty());
    }

    @Test
    void cannotDeactivateSelfOrLastAdmin() {
        assertThrows(IllegalStateException.class, () -> admin.setUserStatus(
                bootstrapAdmin.getId(), User.AccountStatus.INACTIVE, bootstrapAdmin));
        admin.setUserStatus(secondAdmin.getId(), User.AccountStatus.INACTIVE, bootstrapAdmin);
        assertThrows(IllegalStateException.class, () -> admin.setUserStatus(
                bootstrapAdmin.getId(), User.AccountStatus.SUSPENDED, bootstrapAdmin));
    }

    @Test
    void resetPasswordReturnsTemporaryThatWorksAndOldStopsWorking() {
        String temporary = admin.resetPassword(employee.getId(), bootstrapAdmin);
        assertEquals(12, temporary.length());
        User reloaded = admin.loadUser(employee.getId());
        assertTrue(passwordEncoder.matches(temporary, reloaded.getPassword()));
        assertFalse(passwordEncoder.matches("Employee123", reloaded.getPassword()));
    }

    @Test
    void changeOwnPasswordRequiresCurrentAndMatchingConfirmation() {
        assertThrows(IllegalArgumentException.class, () -> admin.changeOwnPassword(
                employee.getId(), "WrongCurrent", "NewPass123", "NewPass123"));
        assertThrows(IllegalArgumentException.class, () -> admin.changeOwnPassword(
                employee.getId(), "Employee123", "NewPass123", "Different123"));
        assertThrows(IllegalArgumentException.class, () -> admin.changeOwnPassword(
                employee.getId(), "Employee123", "short", "short"));
        admin.changeOwnPassword(employee.getId(), "Employee123", "NewPass123", "NewPass123");
        assertTrue(passwordEncoder.matches("NewPass123",
                admin.loadUser(employee.getId()).getPassword()));
    }

    @Test
    void createUserRejectsDuplicateEmailAndShortPassword() {
        assertThrows(IllegalArgumentException.class, () -> admin.createUser(
                "مكرر", "employee@oudda.local", null, "SomePass123",
                User.AccountStatus.ACTIVE, bootstrapAdmin));
        assertThrows(IllegalArgumentException.class, () -> admin.createUser(
                "قصير", "short@oudda.local", null, "short",
                User.AccountStatus.ACTIVE, bootstrapAdmin));
    }

    @Test
    void cannotRenameSeededRole() {
        Role adminRole = roles.findByName("مدير النظام").orElseThrow();
        assertThrows(IllegalStateException.class, () -> admin.updateRole(
                adminRole.getId(), "مدير آخر", null, bootstrapAdmin));
        Role updated = admin.updateRole(adminRole.getId(), "مدير النظام",
                "وصف جديد مسموح", bootstrapAdmin);
        assertEquals("وصف جديد مسموح", updated.getDescription());
    }

    @Test
    void syncRolePermissionsReplacesTheWholeSet() {
        Role custom = admin.createRole("دور اختبار", "للاختبار فقط", bootstrapAdmin);
        admin.syncRolePermissions(custom.getId(), Set.of("ASSET_VIEW", "QR_VIEW"), bootstrapAdmin);
        Role reloaded = admin.loadRole(custom.getId());
        assertEquals(2, reloaded.getPermissions().size());
        admin.syncRolePermissions(custom.getId(), Set.of(), bootstrapAdmin);
        assertEquals(0, admin.loadRole(custom.getId()).getPermissions().size());
    }

    @Test
    void adminActionsAreAudited() {
        long before = activityLogs.count();
        admin.assignRole(employee.getId(),
                roles.findByName("فني الصيانة").orElseThrow().getId(), bootstrapAdmin);
        assertEquals(before + 1, activityLogs.count());
        assertTrue(activityLogs.findTop10ByOrderByCreatedAtDesc().stream()
                .anyMatch(a -> "ROLE_ASSIGN".equals(a.getAction())));
    }
}
