package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.BorrowingService;
import com.oudda.service.ExportService;
import com.oudda.service.ReportService;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الدفعة 4 — التقارير التسعة (FR-194…FR-207) والتصدير الثلاثي
 * (FR-206): CSV بعلامة BOM، وExcel يُقرأ مجدداً، وPDF عربي يبدأ
 * بتوقيع PDF ويحمل الخط العربي المضمّن.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReportExportTest {

    @Autowired
    private ReportService reports;

    @Autowired
    private ExportService exportService;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Autowired
    private BorrowingRecordRepository records;

    @Autowired
    private BorrowingService borrowing;

    private Asset asset;
    private User employee;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser(bootstrap, "موظف تقارير", "rep-emp@oudda.local", "الموظف / المستعير");
        AssetCategory category = new AssetCategory();
        category.setName("تقارير");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-REP-001");
        asset.setName("حاسوب التقارير");
        asset.setCategory(category);
        assets.save(asset);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    @Test
    void allNineReportsExistWithCorrectTitles() {
        assertEquals(9, ReportService.REPORT_KEYS.size());
        for (String key : ReportService.REPORT_KEYS) {
            ExportService.ReportTable table = reports.report(key,
                    "asset-lifecycle".equals(key) ? asset.getId() : null);
            assertEquals(ReportService.REPORT_TITLES.get(key), table.title().split(" — ")[0]);
            assertTrue(table.headers().size() >= 2);
        }
    }

    @Test
    void byStatusReportCountsAssets() {
        ExportService.ReportTable table = reports.byStatusReport();
        assertEquals(5, table.rows().size()); // الحالات الخمس
        String availableRow = table.rows().stream()
                .filter(r -> r.get(0).equals("متاح")).findFirst().orElseThrow().get(1);
        assertEquals("1", availableRow);
    }

    @Test
    void overdueReportDerivesFromDueDate() {
        BorrowingRequest request = borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(1), "تدريب", null);
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        User approver = makeUser(bootstrap, "معتمد تقارير", "rep-appr@oudda.local", "مسؤول الاعتماد");
        User storekeeper = makeUser(bootstrap, "أمين تقارير", "rep-store@oudda.local", "أمين المستودع");
        borrowing.approve(approver.getEmail(), request.getId());
        BorrowingRecord record = borrowing.issue(storekeeper.getEmail(), request.getId(), "GOOD", null);
        // «متأخر» مشتقة: يُنقل موعد الإرجاع إلى الماضي مباشرةً في السجل.
        record.setDueAt(LocalDateTime.now().minusDays(2));
        records.save(record);
        assertTrue(record.isOverdue());
        ExportService.ReportTable table = reports.overdueReport();
        assertEquals(1, table.rows().size());
        assertEquals("OUD-REP-001", table.rows().get(0).get(0));
    }

    @Test
    void csvHasBomAndEscapesCommas() {
        ExportService.ReportTable table = new ExportService.ReportTable("اختبار",
                List.of("الاسم", "الوصف"),
                List.of(List.of("أصل، بفاصلة", "نص \"مقتبس\"")));
        byte[] csv = exportService.export(table, ExportService.Format.CSV);
        String text = new String(csv, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("\ufeff"));
        assertTrue(text.contains("\"أصل، بفاصلة\""));
        assertTrue(text.contains("\"نص \"\"مقتبس\"\"\""));
    }

    @Test
    void xlsxRoundTripsThroughPoi() throws Exception {
        ExportService.ReportTable table = new ExportService.ReportTable("اختبار",
                List.of("المعرف", "الاسم"),
                List.of(List.of("OUD-1", "حاسوب")));
        byte[] xlsx = exportService.export(table, ExportService.Format.XLSX);
        assertEquals((byte) 'P', xlsx[0]); // توقيع ZIP
        assertEquals((byte) 'K', xlsx[1]);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            assertEquals("المعرف", workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            assertEquals("حاسوب", workbook.getSheetAt(0).getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    void pdfStartsWithPdfSignatureAndHasArabicFont() {
        assertTrue(ExportService.arabicFontAvailable());
        ExportService.ReportTable table = new ExportService.ReportTable("تقرير الأصول العام",
                List.of("المعرف", "الاسم"),
                List.of(List.of("OUD-1", "حاسوب")));
        byte[] pdf = exportService.export(table, ExportService.Format.PDF);
        assertTrue(pdf.length > 500);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    @Test
    void unknownReportKeyRejected() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> reports.report("no-such-report", null));
    }

    @Test
    void lifecycleReportRequiresAsset() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> reports.report("asset-lifecycle", null));
        ExportService.ReportTable table = reports.assetLifecycleReport(asset.getId());
        assertTrue(table.title().contains("OUD-REP-001"));
    }
}
