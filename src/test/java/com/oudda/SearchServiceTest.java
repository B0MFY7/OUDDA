package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.BorrowingService;
import com.oudda.service.MaintenanceService;
import com.oudda.service.SearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * البحث العام على مستوى الخدمة (§3.19، FR-216…221 — الدفعة 3):
 * ست مجموعات، وكل مجموعة تُصفّى بصلاحية الباحث ونطاقه (FR-221)؛
 * الاستعلام الأقل من حرفين فراغ، والحد 10 نتائج في كل مجموعة.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SearchServiceTest {

    @Autowired
    private SearchService search;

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

    @Autowired
    private MaintenanceService maintenance;

    private User superAdmin;
    private User employee;
    private User employee2;
    private User approver;
    private Asset asset;
    private BorrowingRequest request;
    private MaintenanceRequest report;

    @BeforeEach
    void setUp() {
        superAdmin = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser("موظف بحث", "srch-emp@oudda.local", "الموظف / المستعير");
        employee2 = makeUser("موظف بحث آخر", "srch-emp2@oudda.local", "الموظف / المستعير");
        approver = makeUser("معتمد بحث", "srch-appr@oudda.local", "مسؤول الاعتماد");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب بحث");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-SRCH-001");
        asset.setName("حاسوب البحث الفريد");
        asset.setCategory(category);
        assets.save(asset);

        request = borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(7), "تدريب بحثي", null);
        report = maintenance.createReport(employee.getEmail(), asset.getId(),
                "بلاغ بحثي", "عطل بحثي في الشاشة", null, MaintenanceRequest.Priority.LOW);
    }

    private User makeUser(String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123", User.AccountStatus.ACTIVE, superAdmin);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), superAdmin);
        return user;
    }

    // ---------- الأصول (FR-217) ----------

    @Test
    void searchAssetsByName() {
        SearchService.SearchResults results = search.search(superAdmin, "البحث الفريد");
        assertEquals(1, results.assets().size());
        assertEquals(asset.getId(), results.assets().get(0).id());
        assertEquals("/assets/" + asset.getId(), results.assets().get(0).url());
    }

    @Test
    void searchAssetsByTag() {
        SearchService.SearchResults results = search.search(employee, "OUD-SRCH-001");
        assertEquals(1, results.assets().size());
    }

    // ---------- المستخدمون (FR-218) ----------

    @Test
    void searchUsersByNameForAdmin() {
        SearchService.SearchResults results = search.search(superAdmin, "موظف بحث");
        assertTrue(results.users().stream().anyMatch(h -> h.title().equals("موظف بحث")));
    }

    @Test
    void searchUsersHiddenFromEmployee() {
        SearchService.SearchResults results = search.search(employee, "موظف بحث");
        assertTrue(results.users().isEmpty());
    }

    // ---------- طلبات الاستعارة (FR-219) ----------

    @Test
    void employeeSeesOnlyOwnBorrowingRequest() {
        SearchService.SearchResults results = search.search(employee, "تدريب بحثي");
        assertEquals(1, results.borrowingRequests().size());
        assertEquals(request.getId(), results.borrowingRequests().get(0).id());
    }

    @Test
    void otherEmployeeCannotSeeBorrowingRequest() {
        SearchService.SearchResults results = search.search(employee2, "تدريب بحثي");
        assertTrue(results.borrowingRequests().isEmpty());
    }

    @Test
    void approverFindsRequestByNumericId() {
        SearchService.SearchResults results = search.search(approver, request.getId().toString());
        assertTrue(results.borrowingRequests().stream()
                .anyMatch(h -> h.id().equals(request.getId())));
    }

    // ---------- طلبات الصيانة (FR-219) ----------

    @Test
    void employeeSeesOwnMaintenanceReport() {
        SearchService.SearchResults results = search.search(employee, "بلاغ بحثي");
        assertEquals(1, results.maintenanceRequests().size());
        assertEquals(report.getId(), results.maintenanceRequests().get(0).id());
    }

    @Test
    void otherEmployeeCannotSeeMaintenanceReport() {
        SearchService.SearchResults results = search.search(employee2, "بلاغ بحثي");
        assertTrue(results.maintenanceRequests().isEmpty());
    }

    // ---------- السجلات (FR-220) ----------

    @Test
    void historyHiddenFromEmployeeWithoutPermission() {
        SearchService.SearchResults results = search.search(employee, "BORROWING_REQUEST_CREATED");
        assertTrue(results.history().isEmpty());
    }

    @Test
    void historyVisibleToAdmin() {
        SearchService.SearchResults results = search.search(superAdmin, "BORROWING_REQUEST_CREATED");
        assertFalse(results.history().isEmpty());
    }

    @Test
    void activityHiddenFromEmployeeWithoutPermission() {
        SearchService.SearchResults results = search.search(employee, "BORROWING_REQUEST_CREATE");
        assertTrue(results.activity().isEmpty());
    }

    // ---------- قواعد عامة ----------

    @Test
    void shortQueryReturnsEmpty() {
        SearchService.SearchResults results = search.search(superAdmin, "ح");
        assertTrue(results.isEmpty());
        assertEquals(0, results.total());
    }

    @Test
    void blankQueryReturnsEmpty() {
        SearchService.SearchResults results = search.search(superAdmin, "   ");
        assertTrue(results.isEmpty());
    }

    @Test
    void noMatchReturnsEmpty() {
        SearchService.SearchResults results = search.search(superAdmin, "كلمة غير موجودة إطلاقاً");
        assertTrue(results.isEmpty());
    }

    @Test
    void resultsCappedAtTenPerGroup() {
        AssetCategory category = categories.findAll().get(0);
        for (int i = 0; i < 12; i++) {
            Asset extra = new Asset();
            extra.setAssetTag("OUD-CAP-" + i);
            extra.setName("أصل التغطية " + i);
            extra.setCategory(category);
            assets.save(extra);
        }
        SearchService.SearchResults results = search.search(superAdmin, "أصل التغطية");
        assertEquals(10, results.assets().size());
    }
}
