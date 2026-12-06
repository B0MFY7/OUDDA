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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * الدفعة 8 — الأداء والتوافق (NFR-001…NFR-003، NFR-035/039):
 * قائمة 200 أصل تُصيَّر سريعاً، والبحث أقل من ثانيتين، والواجهة
 * عربية RTL في كل الصفحات. العتبات متساهلة عمداً (بيئة اختبار
 * مشتركة) — الغرض كشف التدهور لا قياساً دقيقاً للإنتاج.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PerformanceRtlTest {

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

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        User manager = admin.createUser("مدير أداء", "perf-am@oudda.local", null, "Password123",
                User.AccountStatus.ACTIVE, bootstrap);
        admin.assignRole(manager.getId(), roles.findByName("مدير الأصول").orElseThrow().getId(), bootstrap);
        managerSession = (MockHttpSession) mockMvc.perform(formLogin()
                        .user("perf-am@oudda.local").password("Password123"))
                .andReturn().getRequest().getSession(false);
        AssetCategory category = new AssetCategory();
        category.setName("أداء");
        categories.save(category);
        for (int i = 0; i < 200; i++) {
            Asset asset = new Asset();
            asset.setAssetTag(String.format("OUD-PERF-%03d", i));
            asset.setName("حاسوب أداء " + i);
            asset.setCategory(category);
            assets.save(asset);
        }
    }

    @Test
    void assetListRendersQuicklyWith200Assets() throws Exception {
        long start = System.currentTimeMillis();
        mockMvc.perform(get("/assets").session(managerSession))
                .andExpect(status().isOk());
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 5000, "قائمة الأصول بطيئة: " + elapsed + "ms");
    }

    @Test
    void searchIsFast() throws Exception {
        long start = System.currentTimeMillis();
        mockMvc.perform(get("/search").session(managerSession).param("q", "حاسوب"))
                .andExpect(status().isOk());
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 2000, "البحث بطيء: " + elapsed + "ms");
    }

    @Test
    void dashboardIsRtlArabic() throws Exception {
        mockMvc.perform(get("/dashboard").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("lang=\"ar\"")));
    }

    @Test
    void loginPageIsRtlArabic() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("dir=\"rtl\"")));
    }
}
