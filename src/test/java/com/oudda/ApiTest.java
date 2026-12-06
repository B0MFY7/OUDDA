package com.oudda;

import com.oudda.api.ApiRateLimitFilter;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * الدفعة 7 — API كاملاً (DR-077…DR-083): مصادقة Basic، تفويض بنفس
 * رموز الصلاحيات، جسم خطأ موحد، حد طلبات 429، توثيق عام، إصدارات
 * في المسار (v1). كل تدفق API يمر عبر خدمات الويب نفسها.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class ApiTest {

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
    private ApiRateLimitFilter rateLimitFilter;

    private User assetManager;
    private User employee;
    private User approver;
    private AssetCategory category;

    @BeforeEach
    void setUp() {
        rateLimitFilter.reset();
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        assetManager = makeUser(bootstrap, "مدير أصول API", "api-am@oudda.local", "مدير الأصول");
        employee = makeUser(bootstrap, "موظف API", "api-emp@oudda.local", "الموظف / المستعير");
        approver = makeUser(bootstrap, "معتمد API", "api-appr@oudda.local", "مسؤول الاعتماد");
        category = new AssetCategory();
        category.setName("API");
        categories.save(category);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder basic(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
            String email) {
        return builder.with(httpBasic(email, "Password123"));
    }

    @Test
    void docsAndOpenApiArePublic() throws Exception {
        mockMvc.perform(get("/api/v1/docs")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/openapi.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").value("3.0.0"))
                .andExpect(jsonPath("$.info.title").value("OUDDA API"));
    }

    @Test
    void apiRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/assets")).andExpect(status().isUnauthorized());
    }

    @Test
    void listAssetsReturnsPagedJson() throws Exception {
        mockMvc.perform(basic(get("/api/v1/assets"), "api-am@oudda.local"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").exists())
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    void createAssetViaApi() throws Exception {
        mockMvc.perform(basic(post("/api/v1/assets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assetTag\":\"OUD-API-001\",\"name\":\"حاسوب API\",\"categoryId\":"
                                + category.getId() + "}"), "api-am@oudda.local"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assetTag").value("OUD-API-001"))
                .andExpect(jsonPath("$.status").value("AVAILABLE"))
                .andExpect(jsonPath("$.qrCode").value("OUDDA:OUD-API-001"));
    }

    @Test
    void employeeCannotCreateAssetViaApi() throws Exception {
        mockMvc.perform(basic(post("/api/v1/assets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assetTag\":\"OUD-API-002\",\"name\":\"حاسوب\",\"categoryId\":"
                                + category.getId() + "}"), "api-emp@oudda.local"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void borrowingFlowViaApi() throws Exception {
        Asset asset = new Asset();
        asset.setAssetTag("OUD-API-100");
        asset.setName("حاسوب الإعارة");
        asset.setCategory(category);
        assets.save(asset);
        // طلب جديد من الموظف.
        String created = mockMvc.perform(basic(post("/api/v1/borrowings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assetId\":" + asset.getId()
                                + ",\"startDate\":\"2026-12-06\",\"dueDate\":\"2026-12-13\","
                                + "\"purpose\":\"تدريب\"}"), "api-emp@oudda.local"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        long requestId = ((Number) com.jayway.jsonpath.JsonPath.read(created, "$.id")).longValue();
        // الموظف لا يعتمد طلبه بنفسه.
        mockMvc.perform(basic(post("/api/v1/borrowings/" + requestId + "/approve"),
                        "api-emp@oudda.local"))
                .andExpect(status().isForbidden());
        // المعتمد يعتمد.
        mockMvc.perform(basic(post("/api/v1/borrowings/" + requestId + "/approve"),
                        "api-appr@oudda.local"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void apiErrorEnvelopeHasNoStackTrace() throws Exception {
        mockMvc.perform(basic(get("/api/v1/assets/999999"), "api-am@oudda.local"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("StackTrace"))));
    }

    @Test
    void rateLimitReturns429After100Requests() throws Exception {
        for (int i = 0; i < 100; i++) {
            mockMvc.perform(basic(get("/api/v1/assets"), "api-am@oudda.local"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(basic(get("/api/v1/assets"), "api-am@oudda.local"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void reportsViaApiReturnJsonRows() throws Exception {
        mockMvc.perform(basic(get("/api/v1/reports/by-status"), "api-am@oudda.local"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").exists())
                .andExpect(jsonPath("$.rows").isArray());
    }

    @Test
    void notificationsViaApi() throws Exception {
        mockMvc.perform(basic(get("/api/v1/notifications"), "api-emp@oudda.local"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(0));
    }
}
