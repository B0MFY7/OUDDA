package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.AssetInspection;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.HistoryService;
import com.oudda.service.InspectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الفحص والتقييم خدمياً (§3.12، FR-125…FR-133، الدفعة 2 — AT-061…AT-064):
 * إنشاء ← تعديل (مسودة) ← تقديم ← مراجعة مع أثرها على حالة الأصل.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InspectionServiceTest {

    @Autowired
    private InspectionService inspections;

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

    private User technician;
    private User orgManager;
    private Asset asset;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        technician = makeUser(bootstrap, "فني فاحص", "insp-tech@oudda.local", "فني الصيانة");
        orgManager = makeUser(bootstrap, "مدير مؤسسة", "insp-org@oudda.local", "مدير المؤسسة");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-INSP-001");
        asset.setName("جهاز عرض");
        asset.setCategory(category);
        assets.save(asset);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    private AssetInspection draft(AssetInspection.InspectionResult result) {
        return inspections.create(technician.getEmail(), asset.getId(),
                AssetInspection.InspectionType.ROUTINE, "GOOD", result,
                "فحص دوري", null, null);
    }

    private AssetInspection submitted(AssetInspection.InspectionResult result) {
        AssetInspection inspection = draft(result);
        inspections.submit(technician.getEmail(), inspection.getId());
        return inspections.getInspection(inspection.getId());
    }

    @Test
    void reviewGoodOnMaintenanceAssetReturnsItToService() {
        asset.setStatus(Asset.AssetStatus.MAINTENANCE);
        assets.save(asset);
        AssetInspection inspection = submitted(AssetInspection.InspectionResult.GOOD);
        inspections.review(orgManager.getEmail(), inspection.getId(), "سليم");
        assertEquals(AssetInspection.InspectionStatus.REVIEWED,
                inspections.getInspection(inspection.getId()).getStatus());
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
        assertTrue(history.historyForAsset(asset.getId()).stream()
                .anyMatch(e -> e.getEventType().equals("INSPECTION_REVIEWED")));
    }

    @Test
    void reviewNotSuitableMarksAssetDamaged() {
        AssetInspection inspection = submitted(AssetInspection.InspectionResult.NOT_SUITABLE);
        inspections.review(orgManager.getEmail(), inspection.getId(), null);
        Asset after = assets.findById(asset.getId()).orElseThrow();
        assertEquals(Asset.AssetStatus.DAMAGED, after.getStatus());
        assertEquals(Asset.ConditionStatus.DAMAGED, after.getConditionStatus());
    }

    @Test
    void reviewNeedsMaintenanceParksAvailableAsset() {
        AssetInspection inspection = submitted(AssetInspection.InspectionResult.NEEDS_MAINTENANCE);
        inspections.review(orgManager.getEmail(), inspection.getId(), null);
        assertEquals(Asset.AssetStatus.MAINTENANCE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
    }

    @Test
    void updateOnlyWhileDraftAndReviewOnlyAfterSubmit() {
        AssetInspection inspection = draft(AssetInspection.InspectionResult.GOOD);
        inspections.update(technician.getEmail(), inspection.getId(),
                AssetInspection.InspectionType.ROUTINE, "FAIR",
                AssetInspection.InspectionResult.GOOD_WITH_NOTES, "ملاحظة");
        assertEquals("FAIR", inspections.getInspection(inspection.getId()).getConditionStatus());
        assertThrows(IllegalStateException.class,
                () -> inspections.review(orgManager.getEmail(), inspection.getId(), null));
        inspections.submit(technician.getEmail(), inspection.getId());
        assertThrows(IllegalStateException.class, () -> inspections.update(
                technician.getEmail(), inspection.getId(),
                AssetInspection.InspectionType.ROUTINE, "GOOD",
                AssetInspection.InspectionResult.GOOD, null));
    }

    @Test
    void createRequiresResultAndValidCondition() {
        assertThrows(IllegalArgumentException.class, () -> inspections.create(
                technician.getEmail(), asset.getId(),
                AssetInspection.InspectionType.ROUTINE, "GOOD", null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> inspections.create(
                technician.getEmail(), asset.getId(),
                AssetInspection.InspectionType.ROUTINE, "BROKEN",
                AssetInspection.InspectionResult.GOOD, null, null, null));
    }
}
