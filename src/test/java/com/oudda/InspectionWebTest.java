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
 * واجهات الفحص (MockMvc + دخول حقيقي): إنشاء ← تقديم ← مراجعة
 * (FR-125…FR-133، AT-061…AT-064).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InspectionWebTest {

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

    private MockHttpSession technicianSession;
    private MockHttpSession orgSession;
    private MockHttpSession employeeSession;
    private Asset asset;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        makeUser(bootstrap, "فني ويب", "web-insp-tech@oudda.local", "فني الصيانة");
        makeUser(bootstrap, "مدير ويب", "web-insp-org@oudda.local", "مدير المؤسسة");
        makeUser(bootstrap, "موظف ويب", "web-insp-emp@oudda.local", "الموظف / المستعير");
        technicianSession = login("web-insp-tech@oudda.local", "Password123");
        orgSession = login("web-insp-org@oudda.local", "Password123");
        employeeSession = login("web-insp-emp@oudda.local", "Password123");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-WEB-INSP-001");
        asset.setName("جهاز عرض ويب");
        asset.setCategory(category);
        asset.setStatus(Asset.AssetStatus.MAINTENANCE);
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

    @Test
    void fullFlowThroughWeb() throws Exception {
        MvcResult created = mockMvc.perform(post("/inspections").session(technicianSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("assetId", asset.getId().toString())
                        .param("inspectionType", "POST_MAINTENANCE")
                        .param("conditionStatus", "GOOD")
                        .param("result", "GOOD")
                        .param("notes", "فحص بعد الصيانة"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/inspections/*"))
                .andReturn();
        String url = created.getResponse().getRedirectedUrl();
        long inspectionId = Long.parseLong(url.substring(url.lastIndexOf('/') + 1));

        mockMvc.perform(get("/inspections/" + inspectionId).session(technicianSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("سليم")))
                .andExpect(content().string(containsString("مسودة")));

        mockMvc.perform(post("/inspections/" + inspectionId + "/submit").session(technicianSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/inspections/" + inspectionId + "/review").session(orgSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("reviewNotes", "مقبول"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/inspections/" + inspectionId).session(orgSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("مراجَع")));
        // المراجعة بنتيجة سليمة تعيد الأصل المتوقف للخدمة (FR-133)
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
    }

    @Test
    void employeeCannotListInspections() throws Exception {
        mockMvc.perform(get("/inspections").session(employeeSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void inspectionListRendersForTechnician() throws Exception {
        mockMvc.perform(get("/inspections").session(technicianSession))
                .andExpect(status().isOk());
    }
}
