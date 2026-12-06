package com.oudda;

import com.oudda.model.Role;
import com.oudda.model.User;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import com.oudda.service.AdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * واجهات إدارة المستخدمين والأدوار (MockMvc + دخول حقيقي):
 * كل صفحة تعمل فعلاً، وكل عملية محكومة بصلاحيتها على مستوى الخادم (AT-024)،
 * وقواعد الحماية تظهر رسائل عربية واضحة (AT-025).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminWebTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminService admin;

    @Autowired
    private UserRepository users;

    @Autowired
    private RoleRepository roles;

    private User adminUser;
    private User employee;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        adminUser = admin.createUser("مدير اختبار", "webadmin@oudda.local", null,
                "WebAdmin123", User.AccountStatus.ACTIVE, bootstrap);
        admin.assignRole(adminUser.getId(),
                roles.findByName("مدير النظام").orElseThrow().getId(), bootstrap);
        employee = admin.createUser("موظف ويب", "webemployee@oudda.local", null,
                "WebEmployee123", User.AccountStatus.ACTIVE, bootstrap);
        admin.assignRole(employee.getId(),
                roles.findByName("الموظف / المستعير").orElseThrow().getId(), bootstrap);

        MvcResult login = mockMvc.perform(formLogin().user("webadmin@oudda.local").password("WebAdmin123"))
                .andExpect(authenticated())
                .andReturn();
        adminSession = (MockHttpSession) login.getRequest().getSession();
    }

    @Test
    void adminUsersPageRendersForAdmin() throws Exception {
        mockMvc.perform(get("/admin/users").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(containsString("webemployee@oudda.local")));
    }

    @Test
    void adminPagesRequireAuthentication() throws Exception {
        mockMvc.perform(get("/admin/users"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/admin/roles"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void employeeWithoutAccountViewGetsForbiddenOnAdminPages() throws Exception {
        MvcResult login = mockMvc.perform(formLogin()
                        .user("webemployee@oudda.local").password("WebEmployee123"))
                .andExpect(authenticated()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession();
        mockMvc.perform(get("/admin/users").session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/roles").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void createUserViaFormWorks() throws Exception {
        mockMvc.perform(post("/admin/users").session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("name", "جديد")
                        .param("email", "newuser@oudda.local")
                        .param("password", "NewUser123")
                        .param("accountStatus", "ACTIVE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/admin/users/*"));
        assertTrue(users.findByEmail("newuser@oudda.local").isPresent());
    }

    @Test
    void assignAndRevokeRoleViaFormWork() throws Exception {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        mockMvc.perform(post("/admin/users/" + employee.getId() + "/roles").session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("roleId", approver.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/users/" + employee.getId()));
        assertTrue(admin.loadUser(employee.getId()).hasPermission("BORROWING_APPROVE"));

        mockMvc.perform(post("/admin/users/" + employee.getId() + "/roles/" + approver.getId() + "/revoke")
                        .session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection());
        assertTrue(!admin.loadUser(employee.getId()).hasPermission("BORROWING_APPROVE"));
    }

    @Test
    void deleteAssignedRoleShowsArabicError() throws Exception {
        Role approver = roles.findByName("مسؤول الاعتماد").orElseThrow();
        admin.assignRole(employee.getId(), approver.getId(), adminUser);
        mockMvc.perform(post("/admin/roles/" + approver.getId() + "/delete").session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/roles/" + approver.getId()))
                .andExpect(flash().attributeExists("error"));
        assertTrue(roles.findById(approver.getId()).isPresent());
    }

    @Test
    void deleteSelfShowsArabicError() throws Exception {
        mockMvc.perform(post("/admin/users/" + adminUser.getId() + "/delete").session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/users/" + adminUser.getId()))
                .andExpect(flash().attributeExists("error"));
        assertTrue(users.findById(adminUser.getId()).isPresent());
    }

    @Test
    void resetPasswordShowsTemporaryOnce() throws Exception {
        mockMvc.perform(post("/admin/users/" + employee.getId() + "/reset-password")
                        .session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/users/" + employee.getId()))
                .andExpect(flash().attributeExists("tempPassword"));
        mockMvc.perform(get("/admin/users/" + employee.getId()).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(containsString("كلمة المرور المؤقتة")));
    }

    @Test
    void syncRolePermissionsViaFormWorks() throws Exception {
        Role custom = admin.createRole("دور ويب", null, adminUser);
        mockMvc.perform(post("/admin/roles/" + custom.getId() + "/permissions").session(adminSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("permissions", "ASSET_VIEW", "QR_VIEW"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/roles/" + custom.getId()));
        assertEquals(2, admin.loadRole(custom.getId()).getPermissions().size());
    }

    @Test
    void changeOwnPasswordViaFormWorks() throws Exception {
        MvcResult login = mockMvc.perform(formLogin()
                        .user("webemployee@oudda.local").password("WebEmployee123"))
                .andExpect(authenticated()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession();
        mockMvc.perform(post("/account/password").session(session)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("currentPassword", "WebEmployee123")
                        .param("newPassword", "ChangedPass123")
                        .param("confirmPassword", "ChangedPass123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
        // الدخول بالكلمة الجديدة يعمل.
        mockMvc.perform(formLogin().user("webemployee@oudda.local").password("ChangedPass123"))
                .andExpect(authenticated());
    }
}
