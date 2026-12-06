package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.HistoryService;
import com.oudda.service.MaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الصيانة والأعطال خدمياً (§3.13، FR-134…FR-154، الدفعة 2 — AT-065…AT-071):
 * بلاغ ← إسناد ← بدء ← إكمال موثق ← مراجعة وإعادة للخدمة.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MaintenanceServiceTest {

    @Autowired
    private MaintenanceService maintenance;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Autowired
    private HistoryService history;

    private User employee;
    private User technician;
    private User otherTechnician;
    private User orgManager;
    private Asset asset;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser(bootstrap, "موظف مبلِّغ", "mnt-emp@oudda.local", "الموظف / المستعير");
        technician = makeUser(bootstrap, "فني صيانة", "mnt-tech@oudda.local", "فني الصيانة");
        otherTechnician = makeUser(bootstrap, "فني آخر", "mnt-tech2@oudda.local", "فني الصيانة");
        orgManager = makeUser(bootstrap, "مدير مؤسسة", "mnt-org@oudda.local", "مدير المؤسسة");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-MNT-001");
        asset.setName("طابعة");
        asset.setCategory(category);
        assets.save(asset);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    private MaintenanceRequest openReport() {
        return maintenance.createReport(employee.getEmail(), asset.getId(),
                "الطابعة لا تطبع", "تتوقف في منتصف الصفحة", "ميكانيكي",
                MaintenanceRequest.Priority.HIGH);
    }

    private MaintenanceRequest inProgress() {
        MaintenanceRequest request = openReport();
        maintenance.assign(orgManager.getEmail(), request.getId(), technician.getId());
        maintenance.start(technician.getEmail(), request.getId());
        return maintenance.getRequest(request.getId());
    }

    @Test
    void fullFlow_reportAssignStartCompleteReviewReturnsAssetToService() {
        MaintenanceRequest request = openReport();
        assertEquals(MaintenanceRequest.MaintenanceStatus.OPEN, request.getStatus());

        maintenance.assign(orgManager.getEmail(), request.getId(), technician.getId());
        assertEquals(MaintenanceRequest.MaintenanceStatus.ASSIGNED,
                maintenance.getRequest(request.getId()).getStatus());

        maintenance.start(technician.getEmail(), request.getId());
        assertEquals(Asset.AssetStatus.MAINTENANCE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
        assertEquals(1, maintenance.recordsForRequest(
                maintenance.getRequest(request.getId())).size());

        maintenance.complete(technician.getEmail(), request.getId(),
                "استبدال بكرة السحب", "بكرة سحب", new BigDecimal("45.50"), "SAR",
                "أُصلح العطل وعادت الطابعة للعمل", "GOOD", null);
        MaintenanceRequest completed = maintenance.getRequest(request.getId());
        assertEquals(MaintenanceRequest.MaintenanceStatus.COMPLETED, completed.getStatus());
        // الإكمال وحده لا يعيد الأصل للخدمة (FR-152)
        assertEquals(Asset.AssetStatus.MAINTENANCE,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        maintenance.review(orgManager.getEmail(), request.getId(), true, "نتيجة مقبولة");
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        List<String> events = history.historyForAsset(asset.getId()).stream()
                .map(e -> e.getEventType()).toList();
        assertTrue(events.contains("MAINTENANCE_REPORTED"));
        assertTrue(events.contains("MAINTENANCE_ASSIGNED"));
        assertTrue(events.contains("MAINTENANCE_STARTED"));
        assertTrue(events.contains("MAINTENANCE_COMPLETED"));
        assertTrue(events.contains("MAINTENANCE_REVIEWED"));
    }

    @Test
    void assignOnlyToRealTechnician() {
        MaintenanceRequest request = openReport();
        assertThrows(IllegalStateException.class, () -> maintenance.assign(
                orgManager.getEmail(), request.getId(), employee.getId()));
    }

    @Test
    void startOnlyByAssignedTechnicianAndAfterAssign() {
        MaintenanceRequest request = openReport();
        assertThrows(IllegalStateException.class,
                () -> maintenance.start(technician.getEmail(), request.getId()));
        maintenance.assign(orgManager.getEmail(), request.getId(), technician.getId());
        assertThrows(IllegalStateException.class,
                () -> maintenance.start(otherTechnician.getEmail(), request.getId()));
    }

    @Test
    void completeRequiresActionAndResult() {
        MaintenanceRequest request = inProgress();
        assertThrows(IllegalArgumentException.class, () -> maintenance.complete(
                technician.getEmail(), request.getId(), "  ", null, null, null,
                "نتيجة", "GOOD", null));
        assertThrows(IllegalArgumentException.class, () -> maintenance.complete(
                technician.getEmail(), request.getId(), "إصلاح", null, null, null,
                "  ", "GOOD", null));
    }

    @Test
    void reviewRejectReopensThenCompleteAgain() {
        MaintenanceRequest request = inProgress();
        maintenance.complete(technician.getEmail(), request.getId(),
                "إصلاح مؤقت", null, null, null, "أُصلح جزئياً", "POOR", null);
        maintenance.review(orgManager.getEmail(), request.getId(), false, "الإصلاح غير كافٍ");
        assertEquals(MaintenanceRequest.MaintenanceStatus.IN_PROGRESS,
                maintenance.getRequest(request.getId()).getStatus());
        assertNull(maintenance.getRequest(request.getId()).getCompletedAt());
        maintenance.complete(technician.getEmail(), request.getId(),
                "استبدال القطعة كاملة", "قطعة بديلة", null, null, "أُصلح نهائياً", "GOOD", null);
        maintenance.review(orgManager.getEmail(), request.getId(), true, null);
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
    }

    @Test
    void completeWithDamagedFinalConditionMarksAssetDamaged() {
        MaintenanceRequest request = inProgress();
        maintenance.complete(technician.getEmail(), request.getId(),
                "فحص شامل", null, null, null, "اللوحة الأم محترقة", "DAMAGED", null);
        assertEquals(Asset.AssetStatus.DAMAGED,
                assets.findById(asset.getId()).orElseThrow().getStatus());
        maintenance.review(orgManager.getEmail(), request.getId(), true, null);
        assertEquals(Asset.AssetStatus.DAMAGED,
                assets.findById(asset.getId()).orElseThrow().getStatus());
    }

    @Test
    void createOnRetiredAssetRejectedAndBlankReportRejected() {
        asset.setStatus(Asset.AssetStatus.RETIRED);
        assets.save(asset);
        assertThrows(IllegalStateException.class, () -> maintenance.createReport(
                employee.getEmail(), asset.getId(), "عطل", "وصف", null,
                MaintenanceRequest.Priority.LOW));
        asset.setStatus(Asset.AssetStatus.AVAILABLE);
        assets.save(asset);
        assertThrows(IllegalArgumentException.class, () -> maintenance.createReport(
                employee.getEmail(), asset.getId(), "  ", "وصف", null,
                MaintenanceRequest.Priority.LOW));
    }

    @Test
    void rejectReportRequiresReason() {
        MaintenanceRequest request = openReport();
        assertThrows(IllegalArgumentException.class,
                () -> maintenance.rejectReport(orgManager.getEmail(), request.getId(), "  "));
        maintenance.rejectReport(orgManager.getEmail(), request.getId(), "بلاغ مكرر");
        assertEquals(MaintenanceRequest.MaintenanceStatus.REJECTED,
                maintenance.getRequest(request.getId()).getStatus());
    }
}
