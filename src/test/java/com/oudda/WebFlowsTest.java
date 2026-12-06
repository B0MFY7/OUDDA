package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * الدفعة 8 — اختبارات ميزة لصفحات الدفعات 4–6 عبر الويب (MockMvc +
 * دخول حقيقي): الجرد والتقارير وQR والإشعارات والإعدادات والتدقيق
 * والاستيراد والتصدير — كل صفحة تُصيَّر وكل تدفق POST يعمل.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WebFlowsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    private MockHttpSession managerSession;
    private MockHttpSession adminSession;
    private MockHttpSession auditorSession;
    private MockHttpSession employeeSession;
    private Asset asset;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        makeUser(bootstrap, "مدير أصول ويب", "wf-am@oudda.local", "مدير الأصول");
        makeUser(bootstrap, "موظف ويب", "wf-emp@oudda.local", "الموظف / المستعير");
        makeUser(bootstrap, "مراجع ويب", "wf-aud@oudda.local", "المراجع");
        managerSession = login("wf-am@oudda.local");
        adminSession = login("admin@oudda.local", "Admin123!");
        auditorSession = login("wf-aud@oudda.local");
        employeeSession = login("wf-emp@oudda.local");
        AssetCategory category = new AssetCategory();
        category.setName("ويب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-WF-001");
        asset.setName("حاسوب الويب");
        asset.setCategory(category);
        assets.save(asset);
    }

    private void makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
    }

    private MockHttpSession login(String email) throws Exception {
        return login(email, "Password123");
    }

    private MockHttpSession login(String email, String password) throws Exception {
        // مدير النظام المزروع كلمته عشوائية تُطبع في السجل فقط (الدفعة 1) —
        // فجلسة الإدارة في الاختبار لمستخدم مدير نظام معروف أنشئ هنا.
        if ("admin@oudda.local".equals(email)) {
            User bootstrap = admin.loadUserByEmail(email);
            User testAdmin = admin.createUser("مدير اختبار", "wf-sysadmin@oudda.local", null,
                    "Password123", User.AccountStatus.ACTIVE, bootstrap);
            admin.assignRole(testAdmin.getId(),
                    roles.findByName("مدير النظام").orElseThrow().getId(), bootstrap);
            return (MockHttpSession) mockMvc.perform(formLogin()
                            .user("wf-sysadmin@oudda.local").password("Password123"))
                    .andReturn().getRequest().getSession(false);
        }
        return (MockHttpSession) mockMvc.perform(formLogin().user(email).password(password))
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void inventoryPagesRenderAndFlowWorks() throws Exception {
        mockMvc.perform(get("/inventories").session(managerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/inventories/new").session(managerSession)).andExpect(status().isOk());
        mockMvc.perform(post("/inventories").session(managerSession).with(csrf())
                        .param("name", "جرد الويب"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/inventories/*"));
    }

    @Test
    void reportsPagesRenderAndExport() throws Exception {
        mockMvc.perform(get("/reports").session(managerSession)).andExpect(status().isOk());
        mockMvc.perform(get("/reports/by-status").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("متاح")));
        mockMvc.perform(get("/reports/by-status/export").session(managerSession)
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("متاح")));
        mockMvc.perform(get("/reports/by-status/export").session(managerSession)
                        .param("format", "pdf"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/reports/by-status/export").session(managerSession)
                        .param("format", "xlsx"))
                .andExpect(status().isOk());
    }

    @Test
    void qrPagesRender() throws Exception {
        mockMvc.perform(get("/assets/" + asset.getId() + "/qr.png").session(managerSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/assets/" + asset.getId() + "/qr-label").session(managerSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/qr/scan").session(managerSession))
                .andExpect(status().isOk());
        mockMvc.perform(post("/qr/scan").session(managerSession).with(csrf())
                        .param("code", "OUD-WF-001"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void notificationsPagesRender() throws Exception {
        mockMvc.perform(get("/notifications").session(employeeSession)).andExpect(status().isOk());
    }

    @Test
    void settingsAndBackupPagesRenderForAdmin() throws Exception {
        mockMvc.perform(get("/admin/settings").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/backup").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/system-logs").session(adminSession)).andExpect(status().isOk());
    }

    @Test
    void employeeCannotOpenSettings() throws Exception {
        mockMvc.perform(get("/admin/settings").session(employeeSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditPagesRenderForAuditor() throws Exception {
        mockMvc.perform(get("/admin/audit").session(auditorSession)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/audit/report").session(auditorSession)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/audit/report/export").session(auditorSession)
                        .param("format", "csv"))
                .andExpect(status().isOk());
    }

    @Test
    void assetExportAndImportPagesRender() throws Exception {
        mockMvc.perform(get("/assets/export").session(managerSession).param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("OUD-WF-001")));
        mockMvc.perform(get("/assets/" + asset.getId() + "/history/export")
                        .session(adminSession).param("format", "csv"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/assets/import").session(managerSession)).andExpect(status().isOk());
    }

    @Test
    void importPreviewViaWeb() throws Exception {
        String csv = "assetTag,name,category,location,serialNumber,model,manufacturer,purchaseDate,cost\n"
                + "OUD-WF-IMP,حاسوب مستورد,ويب,,,,,,\n";
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/assets/import")
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file", "assets.csv", "text/csv",
                                csv.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                        .param("mode", "preview")
                        .session(managerSession).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("OUD-WF-IMP")));
    }
}
