package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.AssetInspection;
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
import com.oudda.service.BorrowingService;
import com.oudda.service.InspectionService;
import com.oudda.service.MaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * واجهات المرفقات (MockMvc + دخول حقيقي — FR-222…228، الدفعة 3):
 * رفع/عرض/تنزيل/حذف من المتصفح، ورفض الصلاحية برسالة لا بصفحة خطأ،
 * ورفض التحويل الخارجي في returnTo، وظهور قسم المرفقات في صفحة الأصل.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AttachmentWebTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '4', 10};
    private static final byte[] DOCX = {'P', 'K', 3, 4, 1, 2};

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
    private AttachmentService attachments;

    @Autowired
    private AttachmentRepository attachmentRepo;

    @Autowired
    private BorrowingService borrowing;

    @Autowired
    private MaintenanceService maintenance;

    @Autowired
    private InspectionService inspections;

    private MockHttpSession managerSession;
    private MockHttpSession employeeSession;
    private MockHttpSession employee2Session;
    private Asset asset;
    private BorrowingRequest request;
    private MaintenanceRequest report;
    private AssetInspection inspection;

    @BeforeEach
    void setUp() throws Exception {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        makeUser(bootstrap, "مدير ويب مرفقات", "web-att-mgr@oudda.local", "مدير الأصول");
        makeUser(bootstrap, "موظف ويب مرفقات", "web-att-emp@oudda.local", "الموظف / المستعير");
        makeUser(bootstrap, "موظف ويب مرفقات آخر", "web-att-emp2@oudda.local", "الموظف / المستعير");
        managerSession = login("web-att-mgr@oudda.local", "Password123");
        employeeSession = login("web-att-emp@oudda.local", "Password123");
        employee2Session = login("web-att-emp2@oudda.local", "Password123");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب ويب مرفقات");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-WEB-ATT-001");
        asset.setName("حاسوب ويب مرفقات");
        asset.setCategory(category);
        assets.save(asset);

        request = borrowing.createRequest("web-att-emp@oudda.local", asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(7), "تدريب ويب مرفقات", null);
        report = maintenance.createReport("web-att-emp@oudda.local", asset.getId(),
                "بلاغ ويب مرفقات", "عطل ويب مرفقات", null, MaintenanceRequest.Priority.MEDIUM);
        inspection = inspections.create("web-att-mgr@oudda.local", asset.getId(),
                AssetInspection.InspectionType.ROUTINE, "GOOD",
                AssetInspection.InspectionResult.GOOD, "فحص ويب مرفقات", null, null);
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

    private Attachment uploadAsManager(String fileName, byte[] bytes, String contentType) {
        return attachments.upload("web-att-mgr@oudda.local", "ASSET", asset.getId(),
                new MockMultipartFile("file", fileName, contentType, bytes));
    }

    @Test
    void uploadFromWebRedirectsBackToAssetPage() throws Exception {
        mockMvc.perform(multipart("/attachments")
                        .file(new MockMultipartFile("file", "web.png", "image/png", PNG))
                        .param("attachableType", "ASSET")
                        .param("attachableId", asset.getId().toString())
                        .param("returnTo", "/assets/" + asset.getId())
                        .session(managerSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assets/" + asset.getId()))
                .andExpect(flash().attributeExists("notice"));
        assertEquals(1, attachmentRepo.findByAttachableTypeAndAttachableIdOrderByCreatedAtDesc("ASSET", asset.getId()).size());
    }

    @Test
    void uploadByUnauthorizedUserRedirectsWithError() throws Exception {
        mockMvc.perform(multipart("/attachments")
                        .file(new MockMultipartFile("file", "web.png", "image/png", PNG))
                        .param("attachableType", "ASSET")
                        .param("attachableId", asset.getId().toString())
                        .param("returnTo", "/assets/" + asset.getId())
                        .session(employeeSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assets/" + asset.getId()))
                .andExpect(flash().attributeExists("error"));
        assertEquals(0, attachmentRepo.findByAttachableTypeAndAttachableIdOrderByCreatedAtDesc("ASSET", asset.getId()).size());
    }

    @Test
    void uploadWithExternalReturnToFallsBackToDashboard() throws Exception {
        mockMvc.perform(multipart("/attachments")
                        .file(new MockMultipartFile("file", "web.png", "image/png", PNG))
                        .param("attachableType", "ASSET")
                        .param("attachableId", asset.getId().toString())
                        .param("returnTo", "https://evil.example/x")
                        .session(managerSession)
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    void downloadImageFromWeb() throws Exception {
        Attachment saved = uploadAsManager("pic.png", PNG, "image/png");
        mockMvc.perform(get("/attachments/" + saved.getId() + "/download").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/png"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(content().bytes(PNG));
    }

    @Test
    void viewImageIsInline() throws Exception {
        Attachment saved = uploadAsManager("pic.png", PNG, "image/png");
        mockMvc.perform(get("/attachments/" + saved.getId() + "/view").session(managerSession))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("inline")));
    }

    @Test
    void viewNonInlineFileRedirectsToDownload() throws Exception {
        Attachment saved = uploadAsManager("doc.docx", DOCX,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        mockMvc.perform(get("/attachments/" + saved.getId() + "/view").session(managerSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/attachments/" + saved.getId() + "/download"));
    }

    @Test
    void downloadByStrangerRedirectsToDashboardWithError() throws Exception {
        Attachment saved = attachments.upload("web-att-emp@oudda.local", "BORROWING_REQUEST", request.getId(),
                new MockMultipartFile("file", "doc.pdf", "application/pdf", PDF));
        mockMvc.perform(get("/attachments/" + saved.getId() + "/download").session(employee2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    void deleteFromWebRedirectsBack() throws Exception {
        Attachment saved = uploadAsManager("del.png", PNG, "image/png");
        mockMvc.perform(post("/attachments/" + saved.getId() + "/delete").session(managerSession)
                        .param("returnTo", "/assets/" + asset.getId())
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assets/" + asset.getId()))
                .andExpect(flash().attributeExists("notice"));
        assertTrue(attachmentRepo.findById(saved.getId()).isEmpty());
    }

    @Test
    void assetPageShowsAttachmentsSection() throws Exception {
        uploadAsManager("shown.png", PNG, "image/png");
        mockMvc.perform(get("/assets/" + asset.getId()).session(managerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("المرفقات")))
                .andExpect(content().string(containsString("shown.png")))
                .andExpect(content().string(containsString("رفع مرفق جديد")));
    }

    @Test
    void assetPageForEmployeeHasNoUploadForm() throws Exception {
        mockMvc.perform(get("/assets/" + asset.getId()).session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("المرفقات")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("رفع مرفق جديد"))));
    }

    @Test
    void borrowingPageShowsAttachmentsSection() throws Exception {
        // صاحب الطلب (الموظف) — مدير الأصول بلا BORROWING_APPROVE/ISSUE
        // فلا يحق له عرض طلب غيره (requireCanViewRequest).
        mockMvc.perform(get("/borrowings/" + request.getId()).session(employeeSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("المرفقات")));
    }

    @Test
    void maintenancePageShowsAttachmentsSection() throws Exception {
        mockMvc.perform(get("/maintenance/" + report.getId()).session(managerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("المرفقات")));
    }

    @Test
    void inspectionPageShowsAttachmentsSection() throws Exception {
        mockMvc.perform(get("/inspections/" + inspection.getId()).session(managerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("المرفقات")));
    }
}
