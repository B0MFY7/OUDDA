package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.BorrowingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * الدفعة 8 — اختبارات الأمن (AT-099…AT-108): IDOR (لا وصول لطلب
 * غيرك عبر الويب ولا عبر API)، XSS (Thymeleaf يهرّب HTML)، CSRF
 * (POST بلا رمز مرفوض)، وتسجيل محاولات الدخول الفاشلة (NFR-019).
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class SecurityHardeningTest {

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
    private BorrowingService borrowing;

    private User employee;
    private User otherEmployee;
    private User assetManager;
    private Asset asset;
    private BorrowingRequest request;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser(bootstrap, "موظف أمن", "sec-emp@oudda.local", "الموظف / المستعير");
        otherEmployee = makeUser(bootstrap, "موظف أمن آخر", "sec-emp2@oudda.local", "الموظف / المستعير");
        assetManager = makeUser(bootstrap, "مدير أصول أمن", "sec-am@oudda.local", "مدير الأصول");
        AssetCategory category = new AssetCategory();
        category.setName("أمن");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-SEC-001");
        asset.setName("حاسوب الأمن");
        asset.setCategory(category);
        assets.save(asset);
        request = borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    @Test
    void otherEmployeeCannotViewBorrowingViaWeb() throws Exception {
        // العقد المثبت (الدفعة 2): يُعاد إلى القائمة مع رسالة، ولا تُعرض تفاصيل الطلب.
        mockMvc.perform(get("/borrowings/" + request.getId())
                        .with(user(otherEmployee.getEmail()).password("Password123")
                                .authorities(() -> "BORROWING_VIEW")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("لا يحق لك عرض هذا الطلب")));
    }

    @Test
    void ownerCanViewOwnBorrowingViaWeb() throws Exception {
        mockMvc.perform(get("/borrowings/" + request.getId())
                        .with(user(employee.getEmail()).password("Password123")
                                .authorities(() -> "BORROWING_VIEW")))
                .andExpect(status().isOk());
    }

    @Test
    void xssInAssetNameIsEscaped() throws Exception {
        Asset evil = new Asset();
        evil.setAssetTag("OUD-SEC-XSS");
        evil.setName("<script>alert(1)</script>");
        evil.setCategory(asset.getCategory());
        assets.save(evil);
        mockMvc.perform(get("/assets")
                        .with(user(assetManager.getEmail()).password("Password123")
                                .authorities(() -> "ASSET_VIEW")))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(not(containsString("<script>alert(1)</script>"))))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(containsString("&lt;script&gt;")));
    }

    @Test
    void postWithoutCsrfIsForbidden() throws Exception {
        mockMvc.perform(post("/borrowings")
                        .with(user(employee.getEmail()).password("Password123")
                                .authorities(() -> "BORROWING_CREATE"))
                        .param("assetId", String.valueOf(asset.getId()))
                        .param("startDate", LocalDate.now().toString())
                        .param("dueDate", LocalDate.now().plusDays(2).toString())
                        .param("purpose", "تدريب"))
                .andExpect(status().isForbidden());
    }

    @Test
    void postWithCsrfSucceeds() throws Exception {
        mockMvc.perform(post("/borrowings")
                        .with(user(employee.getEmail()).password("Password123")
                                .authorities(() -> "BORROWING_CREATE"))
                        .with(csrf())
                        .param("assetId", String.valueOf(asset.getId()))
                        .param("startDate", LocalDate.now().toString())
                        .param("dueDate", LocalDate.now().plusDays(2).toString())
                        .param("purpose", "تدريب"))
                .andExpect(status().is3xxRedirection());
    }

    @Autowired
    private com.oudda.repository.ActivityLogRepository activityLogs;

    @Test
    void failedLoginIsAudited() throws Exception {
        mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("username", "no-such-user@oudda.local")
                        .param("password", "wrong"))
                .andExpect(status().is3xxRedirection());
        // مستمع أحداث الأمان (NFR-019) يسجّل المحاولة الفاشلة في التدقيق.
        org.junit.jupiter.api.Assertions.assertTrue(
                activityLogs.findAll().stream()
                        .anyMatch(log -> "LOGIN_FAILED".equals(log.getAction())
                                && log.getDescription().contains("no-such-user@oudda.local")));
    }
}
