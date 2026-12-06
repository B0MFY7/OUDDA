package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.RoleRepository;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * واجهات الصيانة (MockMvc + دخول حقيقي): بلاغ ← إسناد ← بدء ← إكمال
 * ← مراجعة وإعادة للخدمة (FR-134…FR-154، AT-065…AT-071).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MaintenanceWebTest {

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

    @Autowired
    private MaintenanceRequestRepository maintenance;

    private MockHttpSession employeeSession;
    private MockHttpSession technicianSession;
    private MockHttpSession orgSession;
    private MockHttpSession auditorSession;
    private Asset asset;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        makeUser(bootstrap, "موظف ويب", "web-mnt-emp@oudda.local", "الموظف / المستعير");
        makeUser(bootstrap, "فني ويب", "web-mnt-tech@oudda.local", "فني الصيانة");
        makeUser(bootstrap, "مدير ويب", "web-mnt-org@oudda.local", "مدير المؤسسة");
        makeUser(bootstrap, "مراجع ويب", "web-mnt-audit@oudda.local", "المراجع");
        employeeSession = login("web-mnt-emp@oudda.local", "Password123");
        technicianSession = login("web-mnt-tech@oudda.local", "Password123");
        orgSession = login("web-mnt-org@oudda.local", "Password123");
        auditorSession = login("web-mnt-audit@oudda.local", "Password123");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-WEB-MNT-001");
        asset.setName("طابعة ويب");
        asset.setCategory(category);
        assets.save(asset);
    }

    private void makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
    }

    private MockHttpSession login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(formLogin().user(email).password(password))
                .andExpect(status().isFound())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private long createReportId() throws Exception {
        MvcResult result = mockMvc.perform(post("/maintenance").session(employeeSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("assetId", asset.getId().toString())
                        .param("title", "الطابعة لا تطبع")
                        .param("description", "تتوقف في المنتصف")
                        .param("priority", "HIGH"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/maintenance/*"))
                .andReturn();
        String url = result.getResponse().getRedirectedUrl();
        return Long.parseLong(url.substring(url.lastIndexOf('/') + 1));
    }

    @Test
    void fullFlowThroughWeb() throws Exception {
        long requestId = createReportId();
        mockMvc.perform(get("/maintenance/" + requestId).session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("الطابعة لا تطبع")))
                .andExpect(content().string(containsString("مفتوح")));

        Long technicianId = technicianId();
        mockMvc.perform(post("/maintenance/" + requestId + "/assign").session(orgSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("technicianId", technicianId.toString()))
                .andExpect(status().is3xxRedirection());
        assertEquals(MaintenanceRequest.MaintenanceStatus.ASSIGNED,
                maintenance.findById(requestId).orElseThrow().getStatus());

        mockMvc.perform(post("/maintenance/" + requestId + "/start").session(technicianSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection());
        assertEquals(Asset.AssetStatus.MAINTENANCE,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        mockMvc.perform(get("/maintenance/" + requestId + "/complete").session(technicianSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("إكمال الصيانة")));
        mockMvc.perform(post("/maintenance/" + requestId + "/complete").session(technicianSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("actionTaken", "استبدال بكرة السحب")
                        .param("result", "أُصلح العطل")
                        .param("finalCondition", "GOOD"))
                .andExpect(status().is3xxRedirection());
        assertEquals(MaintenanceRequest.MaintenanceStatus.COMPLETED,
                maintenance.findById(requestId).orElseThrow().getStatus());

        mockMvc.perform(post("/maintenance/" + requestId + "/review").session(orgSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("approve", "true"))
                .andExpect(status().is3xxRedirection());
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
        mockMvc.perform(get("/maintenance/" + requestId).session(orgSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("مكتمل")))
                .andExpect(content().string(containsString("استبدال بكرة السحب")));
    }

    private Long technicianId() {
        return admin.loadUserByEmail("web-mnt-tech@oudda.local").getId();
    }

    @Test
    void employeeCannotAssign() throws Exception {
        long requestId = createReportId();
        mockMvc.perform(post("/maintenance/" + requestId + "/assign").session(employeeSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("technicianId", technicianId().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditorCanViewReport() throws Exception {
        long requestId = createReportId();
        mockMvc.perform(get("/maintenance/" + requestId).session(auditorSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("الطابعة لا تطبع")));
    }

    @Test
    void maintenanceListRenders() throws Exception {
        createReportId();
        mockMvc.perform(get("/maintenance").session(orgSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("الطابعة لا تطبع")));
    }
}
