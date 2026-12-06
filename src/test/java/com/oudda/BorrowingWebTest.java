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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * واجهات الاستعارة (MockMvc + دخول حقيقي): التدفق كاملاً من الواجهة
 * حتى قاعدة البيانات — طلب ← اعتماد ← تسليم ← تمديد ← إرجاع
 * (FR-086…FR-124، AT-047…AT-060)، و403 لمن بلا صلاحية.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BorrowingWebTest {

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
    private com.oudda.repository.BorrowingRecordRepository recordRepo;

    private MockHttpSession employeeSession;
    private MockHttpSession approverSession;
    private MockHttpSession storekeeperSession;
    private MockHttpSession otherEmployeeSession;
    private Asset asset;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        makeUser(bootstrap, "موظف ويب", "web-bor-emp@oudda.local", "Password123", "الموظف / المستعير");
        makeUser(bootstrap, "موظف ويب آخر", "web-bor-emp2@oudda.local", "Password123", "الموظف / المستعير");
        makeUser(bootstrap, "معتمد ويب", "web-bor-appr@oudda.local", "Password123", "مسؤول الاعتماد");
        makeUser(bootstrap, "أمين ويب", "web-bor-store@oudda.local", "Password123", "أمين المستودع");
        employeeSession = login("web-bor-emp@oudda.local", "Password123");
        otherEmployeeSession = login("web-bor-emp2@oudda.local", "Password123");
        approverSession = login("web-bor-appr@oudda.local", "Password123");
        storekeeperSession = login("web-bor-store@oudda.local", "Password123");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-WEB-BOR-001");
        asset.setName("حاسوب ويب");
        asset.setCategory(category);
        assets.save(asset);
    }

    private void makeUser(User actor, String name, String email, String password, String roleName) {
        User user = admin.createUser(name, email, null, password, User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
    }

    private MockHttpSession login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(formLogin().user(email).password(password))
                .andExpect(status().isFound())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private long createRequestId() throws Exception {
        MvcResult result = mockMvc.perform(post("/borrowings").session(employeeSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("assetId", asset.getId().toString())
                        .param("startDate", LocalDate.now().toString())
                        .param("dueDate", LocalDate.now().plusDays(7).toString())
                        .param("purpose", "تدريب ويب"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/borrowings/*"))
                .andReturn();
        String url = result.getResponse().getRedirectedUrl();
        return Long.parseLong(url.substring(url.lastIndexOf('/') + 1));
    }

    @Test
    void fullFlowThroughWeb() throws Exception {
        long requestId = createRequestId();
        mockMvc.perform(get("/borrowings/" + requestId).session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("حاسوب ويب")))
                .andExpect(content().string(containsString("معلّق")));

        mockMvc.perform(post("/borrowings/" + requestId + "/approve").session(approverSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/borrowings/" + requestId));

        mockMvc.perform(post("/borrowings/" + requestId + "/issue").session(storekeeperSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("checkoutCondition", "GOOD"))
                .andExpect(status().is3xxRedirection());
        assertEquals(Asset.AssetStatus.BORROWED,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        long recordId = recordRepo.findAll().stream()
                .filter(r -> r.getAsset().getId().equals(asset.getId()))
                .findFirst().orElseThrow().getId();
        mockMvc.perform(post("/borrowings/records/" + recordId + "/extensions").session(employeeSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("newDueDate", LocalDate.now().plusDays(14).toString())
                        .param("reason", "أحتاجه أكثر"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/borrowings/" + requestId).session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("طلب تمديد")));

        mockMvc.perform(post("/borrowings/records/" + recordId + "/return").session(storekeeperSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .param("returnCondition", "GOOD"))
                .andExpect(status().is3xxRedirection());
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
        mockMvc.perform(get("/borrowings/" + requestId).session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("مُرجَعة")));
    }

    @Test
    void employeeCannotApprove() throws Exception {
        long requestId = createRequestId();
        mockMvc.perform(post("/borrowings/" + requestId + "/approve").session(employeeSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/borrowings"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void strangerCannotViewOthersRequest() throws Exception {
        long requestId = createRequestId();
        mockMvc.perform(get("/borrowings/" + requestId).session(otherEmployeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("لا يحق لك عرض هذا الطلب")));
    }

    @Test
    void borrowingListRenders() throws Exception {
        createRequestId();
        mockMvc.perform(get("/borrowings").session(approverSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("حاسوب ويب")));
    }
}
