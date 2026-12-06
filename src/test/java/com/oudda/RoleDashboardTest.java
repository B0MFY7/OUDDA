package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.BorrowingRequestRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.DashboardService;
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

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * لوحات التحكم حسب الدور (FR-028…FR-042): كل دور يرى عدّادات وقوائم تخصه
 * فعلاً — بلا أرقام وهمية — وصفحة اللوحة تُصيَّر بنجاح لكل دور (AT-026…030).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RoleDashboardTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Autowired
    private BorrowingRequestRepository requests;

    @Autowired
    private BorrowingRecordRepository records;

    @Autowired
    private MaintenanceRequestRepository maintenance;

    private User employee;
    private User approver;
    private User technician;
    private User auditor;
    private User storekeeper;
    private Asset asset;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser(bootstrap, "موظف اللوحة", "dash-emp@oudda.local", "الموظف / المستعير");
        approver = makeUser(bootstrap, "معتمد اللوحة", "dash-appr@oudda.local", "مسؤول الاعتماد");
        technician = makeUser(bootstrap, "فني اللوحة", "dash-tech@oudda.local", "فني الصيانة");
        auditor = makeUser(bootstrap, "مراجع اللوحة", "dash-audit@oudda.local", "المراجع");
        storekeeper = makeUser(bootstrap, "أمين اللوحة", "dash-store@oudda.local", "أمين المستودع");

        asset = new Asset();
        asset.setAssetTag("OUD-DASH-001");
        asset.setName("حاسوب محمول");
        com.oudda.model.AssetCategory category = new com.oudda.model.AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset.setCategory(category);
        assets.save(asset);

        BorrowingRequest pending = new BorrowingRequest();
        pending.setAsset(asset);
        pending.setRequester(employee);
        pending.setStatus(BorrowingRequest.RequestStatus.PENDING);
        pending.setDueDate(LocalDate.now().plusDays(3));
        requests.save(pending);

        BorrowingRequest approved = new BorrowingRequest();
        approved.setAsset(asset);
        approved.setRequester(employee);
        approved.setStatus(BorrowingRequest.RequestStatus.APPROVED);
        approved.setDueDate(LocalDate.now().plusDays(5));
        requests.save(approved);

        BorrowingRecord active = new BorrowingRecord();
        active.setAsset(asset);
        active.setBorrower(employee);
        active.setStatus(BorrowingRecord.RecordStatus.ACTIVE);
        active.setBorrowedAt(LocalDateTime.now().minusDays(1));
        active.setDueAt(LocalDateTime.now().plusDays(2));
        records.save(active);

        BorrowingRecord overdue = new BorrowingRecord();
        overdue.setAsset(asset);
        overdue.setBorrower(employee);
        overdue.setStatus(BorrowingRecord.RecordStatus.ACTIVE);
        overdue.setBorrowedAt(LocalDateTime.now().minusDays(5));
        overdue.setDueAt(LocalDateTime.now().minusDays(1));
        records.save(overdue);

        MaintenanceRequest assigned = new MaintenanceRequest();
        assigned.setAsset(asset);
        assigned.setReportedBy(employee);
        assigned.setAssignedTo(technician);
        assigned.setTitle("شاشة مكسورة");
        assigned.setStatus(MaintenanceRequest.MaintenanceStatus.ASSIGNED);
        assigned.setReportedAt(LocalDateTime.now().minusHours(2));
        maintenance.save(assigned);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    @Test
    void employeeSeesOwnRequestsAndBorrowingsOnly() {
        DashboardService.RoleDashboard dash = dashboardService.dashboardFor("dash-emp@oudda.local");
        assertFalse(dash.showAssetStats());
        assertFalse(dash.showPendingRequests());
        assertTrue(dash.showMyRequests());
        assertEquals(2, dash.myRequests().size());
        assertTrue(dash.showMyBorrowings());
        assertEquals(2, dash.myBorrowings().size());
        assertEquals(1, dash.myOverdueCount());
        assertFalse(dash.showRecentActivity());
    }

    @Test
    void approverSeesPendingRequests() {
        DashboardService.RoleDashboard dash = dashboardService.dashboardFor("dash-appr@oudda.local");
        assertTrue(dash.showPendingRequests());
        assertEquals(1, dash.pendingRequestCount());
        assertEquals(1, dash.pendingRequests().size());
        assertEquals("حاسوب محمول", dash.pendingRequests().get(0).assetName());
        assertFalse(dash.showMyBorrowings());
    }

    @Test
    void technicianSeesAssignedMaintenance() {
        DashboardService.RoleDashboard dash = dashboardService.dashboardFor("dash-tech@oudda.local");
        assertTrue(dash.showAssignedMaintenance());
        assertEquals(1, dash.assignedMaintenance().size());
        assertEquals("شاشة مكسورة", dash.assignedMaintenance().get(0).title());
        assertTrue(dash.showOpenMaintenance());
    }

    @Test
    void storekeeperSeesApprovedAwaitingIssueAndOverdue() {
        DashboardService.RoleDashboard dash = dashboardService.dashboardFor("dash-store@oudda.local");
        assertTrue(dash.showApprovedAwaitingIssue());
        assertEquals(1, dash.approvedRequests().size());
        assertTrue(dash.showOverdue());
        assertEquals(1, dash.overdueCount());
        assertTrue(dash.showAssetStats());
    }

    @Test
    void auditorSeesRecentActivityButNoAssetStats() {
        DashboardService.RoleDashboard dash = dashboardService.dashboardFor("dash-audit@oudda.local");
        assertTrue(dash.showRecentActivity());
        assertFalse(dash.recentActivity().isEmpty());
        assertFalse(dash.showAssetStats());
        assertFalse(dash.showPendingRequests());
    }

    @Test
    void adminSeesAdminCountsAndActivity() {
        DashboardService.RoleDashboard dash = dashboardService.dashboardFor("admin@oudda.local");
        assertTrue(dash.showAdminCounts());
        assertTrue(dash.userCount() >= 6);
        assertEquals(8, dash.roleCount());
        assertTrue(dash.showAssetStats());
        assertTrue(dash.showRecentActivity());
    }

    @Test
    void dashboardPageRendersForEveryRole() throws Exception {
        assertDashboardRenders("dash-emp@oudda.local", "طلباتي");
        assertDashboardRenders("dash-appr@oudda.local", "طلبات استعارة معلّقة");
        assertDashboardRenders("dash-tech@oudda.local", "طلبات الصيانة المسندة إليّ");
        assertDashboardRenders("dash-store@oudda.local", "بانتظار التسليم");
        assertDashboardRenders("dash-audit@oudda.local", "أحدث الأنشطة");
    }

    @Test
    @org.springframework.security.test.context.support.WithMockUser(
            username = "admin@oudda.local",
            authorities = {"REPORTDASHBOARDVIEW", "ACCOUNT_VIEW", "ROLE_VIEW", "ASSET_VIEW", "AUDITLOGVIEW"})
    void dashboardPageRendersForAdmin() throws Exception {
        // كلمة المرور المولّدة للمدير الأول عشوائية ولا تُعرف في الاختبار،
        // فيُستخدم مستخدم وهمي بنفس البريد — وdashboardFor يحمّل المستخدم
        // الحقيقي من قاعدة البيانات بالبريد.
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("المستخدمون")))
                .andExpect(content().string(containsString("أحدث الأنشطة")));
    }

    private void assertDashboardRenders(String email, String expectedSnippet) throws Exception {
        MvcResult login = mockMvc.perform(formLogin().user(email).password("Password123"))
                .andExpect(authenticated()).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession();
        mockMvc.perform(get("/dashboard").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(expectedSnippet)));
    }
}
