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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * واجهة البحث العام (MockMvc + دخول حقيقي — §3.19، FR-216…221، الدفعة 3):
 * صفحة النتائج تعرض المجموعات المسموحة فقط، والاستعلام القصير يُرشد،
 * وبلا دخول يُحوَّل إلى تسجيل الدخول.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SearchWebTest {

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

    private MockHttpSession adminSession;
    private MockHttpSession employeeSession;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        makeUser(bootstrap, "مدير ويب بحث", "web-srch-admin@oudda.local", "مدير النظام");
        makeUser(bootstrap, "موظف ويب بحث", "web-srch-emp@oudda.local", "الموظف / المستعير");
        adminSession = login("web-srch-admin@oudda.local", "Password123");
        employeeSession = login("web-srch-emp@oudda.local", "Password123");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب ويب بحث");
        categories.save(category);
        Asset asset = new Asset();
        asset.setAssetTag("OUD-WEB-SRCH-001");
        asset.setName("حاسوب الويب الفريد للبحث");
        asset.setCategory(category);
        assets.save(asset);
    }

    private void makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123", User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
    }

    private MockHttpSession login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(formLogin().user(email).password(password))
                .andExpect(status().isFound())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void searchPageFindsAssetByName() throws Exception {
        mockMvc.perform(get("/search").session(adminSession).param("q", "الويب الفريد للبحث"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("حاسوب الويب الفريد للبحث")))
                .andExpect(content().string(containsString("الأصول")));
    }

    @Test
    void searchPageFindsAssetByTagForEmployee() throws Exception {
        mockMvc.perform(get("/search").session(employeeSession).param("q", "OUD-WEB-SRCH-001"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("حاسوب الويب الفريد للبحث")));
    }

    @Test
    void searchPageHidesUsersGroupFromEmployee() throws Exception {
        mockMvc.perform(get("/search").session(employeeSession).param("q", "موظف ويب بحث"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("المستخدمون"))));
    }

    @Test
    void shortQueryShowsHint() throws Exception {
        mockMvc.perform(get("/search").session(adminSession).param("q", "ح"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("حرفين على الأقل")));
    }

    @Test
    void noMatchShowsEmptyMessage() throws Exception {
        mockMvc.perform(get("/search").session(adminSession).param("q", "كلمة غير موجودة إطلاقاً"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("لا توجد نتائج مطابقة")));
    }

    @Test
    void searchRequiresLogin() throws Exception {
        mockMvc.perform(get("/search").param("q", "حاسوب"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login**"));
    }

    @Test
    void dashboardHasSearchBoxAndNavLink() throws Exception {
        mockMvc.perform(get("/dashboard").session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/search")))
                .andExpect(content().string(containsString("global-search")));
    }
}
