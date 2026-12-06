package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.Attachment;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.AttachmentRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.AttachmentService;
import com.oudda.service.AttachmentStorage;
import com.oudda.service.BorrowingService;
import com.oudda.service.MaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * المرفقات على مستوى الخدمة (§3.20، FR-222…228 — الدفعة 3):
 * رفع/عرض/تنزيل/حذف مع فحص الصلاحية والنوع والحجم والبصمة السحرية،
 * ووراثة صلاحية السجل الأب (بلا رموز صلاحية جديدة — §2.6 ثابت).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AttachmentServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '4', 10};
    private static final byte[] ZIP = {'P', 'K', 3, 4, 1, 2};
    private static final byte[] TEXT = "hello ouda".getBytes();

    @Autowired
    private AttachmentService attachments;

    @Autowired
    private AttachmentStorage storage;

    @Autowired
    private AttachmentRepository attachmentRepo;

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

    private User assetManager;
    private User employee;
    private User employee2;
    private Asset asset;
    private BorrowingRequest request;
    private MaintenanceRequest report;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        assetManager = makeUser(bootstrap, "مدير أصول اختبار", "att-mgr@oudda.local", "مدير الأصول");
        employee = makeUser(bootstrap, "موظف اختبار", "att-emp@oudda.local", "الموظف / المستعير");
        employee2 = makeUser(bootstrap, "موظف اختبار آخر", "att-emp2@oudda.local", "الموظف / المستعير");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب مرفقات");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-ATT-001");
        asset.setName("حاسوب المرفقات");
        asset.setCategory(category);
        assets.save(asset);

        request = borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(7), "تدريب مرفقات", null);
        report = maintenance.createReport(employee.getEmail(), asset.getId(),
                "شاشة مرفقات", "الشاشة تومض", null, MaintenanceRequest.Priority.MEDIUM);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123", User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    private MultipartFile pngFile(String name) {
        return new MockMultipartFile("file", name, "image/png", PNG);
    }

    // ---------- الرفع ----------

    @Test
    void uploadImageToAssetByAssetManager() {
        Attachment saved = attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(),
                pngFile("photo.png"));
        assertNotNull(saved.getId());
        assertEquals("photo.png", saved.getFileName());
        assertEquals("image/png", saved.getFileType());
        assertEquals((long) PNG.length, saved.getFileSize());
        assertNotNull(saved.getStoragePath());
        assertFalse(saved.getStoragePath().contains(".."));
        assertTrue(Arrays.equals(PNG, storage.load(saved.getStoragePath())));
    }

    @Test
    void uploadToAssetByEmployeeForbidden() {
        assertThrows(IllegalStateException.class, () ->
                attachments.upload(employee.getEmail(), "ASSET", asset.getId(), pngFile("photo.png")));
    }

    @Test
    void uploadToOwnBorrowingRequestByOwner() {
        Attachment saved = attachments.upload(employee.getEmail(), "BORROWING_REQUEST", request.getId(),
                new MockMultipartFile("file", "doc.pdf", "application/pdf", PDF));
        assertEquals("application/pdf", saved.getFileType());
        assertEquals(request.getId(), saved.getAttachableId());
    }

    @Test
    void uploadPdfToMaintenanceByReporter() {
        Attachment saved = attachments.upload(employee.getEmail(), "MAINTENANCE_REQUEST", report.getId(),
                new MockMultipartFile("file", "invoice.pdf", "application/pdf", PDF));
        assertNotNull(saved.getId());
    }

    @Test
    void uploadRejectsDisallowedExtension() {
        MultipartFile exe = new MockMultipartFile("file", "run.exe", "application/octet-stream", TEXT);
        assertThrows(IllegalArgumentException.class, () ->
                attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(), exe));
    }

    @Test
    void uploadRejectsFakePng() {
        MultipartFile fake = new MockMultipartFile("file", "fake.png", "image/png", TEXT);
        assertThrows(IllegalArgumentException.class, () ->
                attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(), fake));
    }

    @Test
    void uploadRejectsOversizedFile() {
        byte[] big = new byte[10 * 1024 * 1024 + 1];
        Arrays.fill(big, (byte) 'a');
        MultipartFile huge = new MockMultipartFile("file", "big.txt", "text/plain", big);
        assertThrows(IllegalArgumentException.class, () ->
                attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(), huge));
    }

    @Test
    void uploadNeutralizesTraversalName() {
        Attachment saved = attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(),
                new MockMultipartFile("file", "../../../evil.txt", "text/plain", TEXT));
        assertEquals("evil.txt", saved.getFileName());
        assertFalse(saved.getStoragePath().contains(".."));
        assertTrue(Arrays.equals(TEXT, storage.load(saved.getStoragePath())));
    }

    @Test
    void uploadRejectsUnknownParentType() {
        assertThrows(IllegalArgumentException.class, () ->
                attachments.upload(assetManager.getEmail(), "NOPE", asset.getId(), pngFile("photo.png")));
    }

    @Test
    void uploadRejectsMissingAsset() {
        assertThrows(IllegalArgumentException.class, () ->
                attachments.upload(assetManager.getEmail(), "ASSET", 987654321L, pngFile("photo.png")));
    }

    // ---------- العرض والتنزيل ----------

    @Test
    void listForReturnsOnlyParentAttachments() {
        attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(), pngFile("a.png"));
        attachments.upload(employee.getEmail(), "BORROWING_REQUEST", request.getId(),
                new MockMultipartFile("file", "b.pdf", "application/pdf", PDF));
        List<Attachment> forAsset = attachments.listFor("ASSET", asset.getId());
        assertEquals(1, forAsset.size());
        assertEquals("a.png", forAsset.get(0).getFileName());
    }

    @Test
    void downloadByOwnerSucceeds() {
        Attachment saved = attachments.upload(employee.getEmail(), "BORROWING_REQUEST", request.getId(),
                new MockMultipartFile("file", "doc.pdf", "application/pdf", PDF));
        byte[] bytes = attachments.bytesFor(employee.getEmail(), saved.getId());
        assertTrue(Arrays.equals(PDF, bytes));
    }

    @Test
    void downloadByOtherEmployeeForbidden() {
        Attachment saved = attachments.upload(employee.getEmail(), "BORROWING_REQUEST", request.getId(),
                new MockMultipartFile("file", "doc.pdf", "application/pdf", PDF));
        assertThrows(IllegalStateException.class, () ->
                attachments.bytesFor(employee2.getEmail(), saved.getId()));
    }

    @Test
    void downloadMissingAttachmentThrows() {
        assertThrows(IllegalArgumentException.class, () ->
                attachments.bytesFor(assetManager.getEmail(), 987654321L));
    }

    @Test
    void inlineViewableRules() {
        assertTrue(attachments.isInlineViewable(pngAttachment()));
        assertTrue(attachments.isInlineViewable(pdfAttachment()));
        assertFalse(attachments.isInlineViewable(zipAttachment()));
        assertTrue(attachments.isImage(pngAttachment()));
        assertFalse(attachments.isImage(pdfAttachment()));
    }

    private Attachment pngAttachment() {
        return attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(), pngFile("x.png"));
    }

    private Attachment pdfAttachment() {
        return attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(),
                new MockMultipartFile("file", "x.pdf", "application/pdf", PDF));
    }

    private Attachment zipAttachment() {
        return attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(),
                new MockMultipartFile("file", "x.zip", "application/zip", ZIP));
    }

    // ---------- الحذف ----------

    @Test
    void deleteRemovesBytesAndHidesRecord() {
        Attachment saved = attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(),
                pngFile("gone.png"));
        String path = saved.getStoragePath();
        attachments.delete(assetManager.getEmail(), saved.getId());
        assertTrue(attachmentRepo.findById(saved.getId()).isEmpty());
        assertThrows(IllegalStateException.class, () -> storage.load(path));
    }

    @Test
    void deleteByEmployeeForbidden() {
        Attachment saved = attachments.upload(assetManager.getEmail(), "ASSET", asset.getId(),
                pngFile("keep.png"));
        assertThrows(IllegalStateException.class, () ->
                attachments.delete(employee.getEmail(), saved.getId()));
        assertTrue(attachmentRepo.findById(saved.getId()).isPresent());
    }

    @Test
    void canUploadReflectsParentPermission() {
        assertTrue(attachments.canUpload(assetManager.getEmail(), "ASSET", asset.getId()));
        assertFalse(attachments.canUpload(employee.getEmail(), "ASSET", asset.getId()));
        assertTrue(attachments.canUpload(employee.getEmail(), "BORROWING_REQUEST", request.getId()));
        assertFalse(attachments.canUpload(employee2.getEmail(), "BORROWING_REQUEST", request.getId()));
    }

    // ---------- تنسيق الحجم ----------

    @Test
    void sizeLabelFormatting() {
        assertEquals("500 بايت", Attachment.formatSize(500));
        assertEquals("2.0 ك.ب", Attachment.formatSize(2048));
        assertEquals("3.0 م.ب", Attachment.formatSize(3 * 1024 * 1024));
    }
}
