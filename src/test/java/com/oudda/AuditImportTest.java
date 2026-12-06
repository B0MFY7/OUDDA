package com.oudda;

import com.oudda.model.ActivityLog;
import com.oudda.model.AssetCategory;
import com.oudda.model.AuditNote;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.AssetImportService;
import com.oudda.service.AuditQueryService;
import com.oudda.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الدفعة 6 — التدقيق (FR-182…193: ملاحظات + تقرير/تصدير) والاستيراد
 * (DR-051…053: فحص قبل الحفظ + تقرير نتائج) وتصدير التاريخ والأصول.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuditImportTest {

    @Autowired
    private AuditQueryService auditQuery;

    @Autowired
    private AuditService audit;

    @Autowired
    private ActivityLogRepository logs;

    @Autowired
    private AssetImportService importService;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    private User auditor;
    private User assetManager;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        auditor = makeUser(bootstrap, "مراجع تدقيق", "aud-imp@oudda.local", "المراجع");
        assetManager = makeUser(bootstrap, "مدير أصول تدقيق", "aud-am@oudda.local", "مدير الأصول");
        AssetCategory category = new AssetCategory();
        category.setName("مستوردة");
        categories.save(category);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    @Test
    void auditNoteAppendsWithoutTouchingLog() {
        audit.log(assetManager, "ASSET_CREATE", "Asset", 99L, "إنشاء أصل اختباري");
        ActivityLog log = logs.findAll().stream()
                .filter(l -> "ASSET_CREATE".equals(l.getAction()))
                .findFirst().orElseThrow();
        String before = log.getDescription();
        AuditNote note = auditQuery.addNote(auditor, log.getId(), null, null,
                "راجعت هذا السجل — التوثيق مكتمل");
        assertEquals("راجعت هذا السجل — التوثيق مكتمل", note.getNote());
        assertEquals(auditor.getId(), note.getAuthor().getId());
        // السجل نفسه لم يتغير إطلاقاً.
        assertEquals(before, auditQuery.getLog(log.getId()).getDescription());
        assertEquals(1, auditQuery.notesForLog(log).size());
    }

    @Test
    void auditNoteRequiresText() {
        assertThrows(IllegalArgumentException.class,
                () -> auditQuery.addNote(auditor, null, "ASSET", 1L, "  "));
    }

    @Test
    void auditReportCountsActions() {
        audit.log(assetManager, "ASSET_CREATE", "Asset", 1L, "أصل 1");
        audit.log(assetManager, "ASSET_CREATE", "Asset", 2L, "أصل 2");
        audit.log(assetManager, "LOGIN_SUCCESS", "User", 1L, "دخول");
        assertEquals(2, auditQuery.actionCounts().get("ASSET_CREATE").intValue());
        assertTrue(auditQuery.auditReportTable().rows().size() >= 3);
        assertEquals("تقرير التدقيق", auditQuery.auditReportTable().title());
    }

    @Test
    void auditSearchFindsByAction() {
        audit.log(assetManager, "ASSET_CREATE", "Asset", 1L, "أصل للبحث");
        var page = auditQuery.search("ASSET_CREATE", 0);
        assertTrue(page.getTotalElements() >= 1);
        assertTrue(auditQuery.search("لا-يوجد-مثل-هذا-الإجراء", 0).getTotalElements() == 0);
    }

    private MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "assets.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void importPreviewValidatesWithoutSaving() throws Exception {
        String content = "assetTag,name,category,location,serialNumber,model,manufacturer,purchaseDate,cost\n"
                + "OUD-IMP-001,حاسوب صالح,مستوردة,,SN-1,موديل,شركة,2026-01-15,1500.50\n"
                + ",بلا معرف,مستوردة,,,,,,\n"
                + "OUD-IMP-002,تصنيف مفقود,لا-يوجد-تصنيف,,,,,,\n";
        AssetImportService.ImportReport report = importService.preview(csv(content));
        assertEquals(3, report.total());
        assertEquals(1, report.imported());
        assertEquals(2, report.rejected());
        assertTrue(assets.findByAssetTag("OUD-IMP-001").isEmpty()); // فحص فقط — بلا حفظ
        assertTrue(report.rows().get(1).message().contains("المعرف"));
        assertTrue(report.rows().get(2).message().contains("التصنيف"));
    }

    @Test
    void importSavesValidRowsOnly() throws Exception {
        String content = "assetTag,name,category,location,serialNumber,model,manufacturer,purchaseDate,cost\n"
                + "OUD-IMP-010,حاسوب أول,مستوردة,,SN-10,,,2026-02-01,100\n"
                + "OUD-IMP-010,مكرر داخل الملف,مستوردة,,,,,,\n"
                + "OUD-IMP-011,تاريخ خاطئ,مستوردة,,,,,2026-13-40,\n";
        AssetImportService.ImportReport report =
                importService.importFile(csv(content), assetManager.getEmail());
        assertEquals(3, report.total());
        assertEquals(1, report.imported());
        assertEquals(2, report.rejected());
        assertTrue(assets.findByAssetTag("OUD-IMP-010").isPresent());
        assertTrue(assets.findByAssetTag("OUD-IMP-011").isEmpty());
    }

    @Test
    void importRejectsBadHeaderAndNonCsv() {
        assertThrows(IllegalArgumentException.class,
                () -> importService.preview(csv("name,tag\nX,Y\n")));
        MockMultipartFile xlsx = new MockMultipartFile("file", "assets.xlsx",
                "application/vnd.ms-excel", "x".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> importService.preview(xlsx));
    }

    @Test
    void importQuotedFieldsWithCommas() throws Exception {
        String content = "assetTag,name,category,location,serialNumber,model,manufacturer,purchaseDate,cost\n"
                + "OUD-IMP-020,\"حاسوب, مع فاصلة\",مستوردة,,,,,,\n";
        AssetImportService.ImportReport report =
                importService.importFile(csv(content), assetManager.getEmail());
        assertEquals(1, report.imported());
        assertEquals("حاسوب, مع فاصلة",
                assets.findByAssetTag("OUD-IMP-020").orElseThrow().getName());
    }
}
