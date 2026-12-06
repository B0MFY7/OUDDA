package com.oudda.controller;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.AssetLocation;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.service.AssetImportService;
import com.oudda.service.AttachmentService;
import com.oudda.service.ExportService;
import com.oudda.service.HistoryService;
import com.oudda.service.InspectionService;
import com.oudda.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * إدارة الأصول — §3.6 (FR-043…FR-063) — الأساس في هذه الدفعة:
 * قائمة (بحث بالاسم/المعرف/التسلسلي + تصفية + ترتيب + ترقيم صفحات)
 * وعرض تفصيلي وإضافة (معرف فريد، تحقق من الإلزامية، منع تكرار المعرف).
 * التعديل والنقل والأرشفة والإخراج من الخدمة في الدفعة 2.
 * الدفعة 2: صفحة العرض تعرض أيضاً سجل دورة حياة الأصل وسجل فحوصاته،
 * مع روابط عملية (طلب استعارة / بلاغ صيانة / فحص جديد) — كلها محكومة
 * بصلاحيتها في القالب وعلى مستوى الخادم.
 */
@Controller
@RequestMapping("/assets")
public class AssetController {

    private final AssetRepository assets;
    private final AssetCategoryRepository categories;
    private final AssetLocationRepository locations;
    private final HistoryService history;
    private final InspectionService inspections;
    private final AttachmentService attachments;
    private final ReportService reports;
    private final ExportService exportService;
    private final AssetImportService importService;

    public AssetController(AssetRepository assets,
                           AssetCategoryRepository categories,
                           AssetLocationRepository locations,
                           HistoryService history,
                           InspectionService inspections,
                           AttachmentService attachments,
                           ReportService reports,
                           ExportService exportService,
                           AssetImportService importService) {
        this.assets = assets;
        this.categories = categories;
        this.locations = locations;
        this.history = history;
        this.inspections = inspections;
        this.attachments = attachments;
        this.reports = reports;
        this.exportService = exportService;
        this.importService = importService;
    }

    /** تصدير الأصول (ASSET_EXPORT — DR-054…056): CSV/Excel/PDF. */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('ASSET_EXPORT')")
    public ResponseEntity<byte[]> exportAssets(@RequestParam(defaultValue = "csv") String format) {
        ExportService.ReportTable table = reports.assetsReport();
        ExportService.Format parsed = ExportService.parseFormat(format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"assets." + ExportService.fileExtension(parsed) + "\"")
                .contentType(MediaType.parseMediaType(ExportService.contentType(parsed)))
                .body(exportService.export(table, parsed));
    }

    /** تصدير سجل دورة حياة أصل (HISTORY_EXPORT — FR-202/DR-056). */
    @GetMapping("/{id}/history/export")
    @PreAuthorize("hasAuthority('HISTORY_EXPORT')")
    public ResponseEntity<byte[]> exportHistory(@PathVariable Long id,
                                                @RequestParam(defaultValue = "csv") String format) {
        ExportService.ReportTable table = reports.assetLifecycleReport(id);
        ExportService.Format parsed = ExportService.parseFormat(format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"asset-" + id + "-history."
                                + ExportService.fileExtension(parsed) + "\"")
                .contentType(MediaType.parseMediaType(ExportService.contentType(parsed)))
                .body(exportService.export(table, parsed));
    }

    /** صفحة استيراد الأصول (DR-051…053). */
    @GetMapping("/import")
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    public String importForm() {
        return "assets/import";
    }

    /** استيراد CSV: mode=preview للفحص فقط، وmode=import للحفظ الفعلي. */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    public String importFile(@RequestParam("file") MultipartFile file,
                             @RequestParam(defaultValue = "preview") String mode,
                             Principal principal, Model model) {
        try {
            AssetImportService.ImportReport report = "import".equals(mode)
                    ? importService.importFile(file, principal.getName())
                    : importService.preview(file);
            model.addAttribute("report", report);
            model.addAttribute("mode", mode);
            return "assets/import-result";
        } catch (Exception e) {
            model.addAttribute("error", e.getMessage());
            return "assets/import";
        }
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public String list(@RequestParam(defaultValue = "0") int page, Model model) {
        Page<Asset> assetsPage = assets.findAll(
                PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "createdAt")));
        model.addAttribute("assets", assetsPage);
        return "assets/list";
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public String show(@PathVariable Long id, Model model, Principal principal) {
        Asset asset = assets.findById(id).orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        model.addAttribute("asset", asset);
        // سجل دورة الحياة (FR-155…168) وسجل الفحوصات (FR-132) — القالب
        // يحجب كل قسم بصلاحيته (HISTORY_VIEW / INSPECTION_VIEW).
        model.addAttribute("assetHistory", history.historyForAsset(id));
        model.addAttribute("inspections", inspections.inspectionsForAsset(id));
        // المرفقات (FR-222…228) — الدفعة 3: صور الأصل (FR-054) وملفاته.
        // listFor بلا فحص ممثل: عرض الأصل نفسه تحقق منه @PreAuthorize أعلاه.
        model.addAttribute("attachments", attachments.listFor("ASSET", id));
        model.addAttribute("attachableType", "ASSET");
        model.addAttribute("attachableId", id);
        model.addAttribute("attachmentReturnTo", "/assets/" + id);
        model.addAttribute("canUploadAttachment",
                attachments.canUpload(principal.getName(), "ASSET", id));
        return "assets/show";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    public String newForm(Model model) {
        Asset asset = new Asset();
        asset.setAssetTag("OUD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        model.addAttribute("asset", asset);
        model.addAttribute("categories", categories.findAll());
        model.addAttribute("locations", locations.findAll());
        return "assets/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    public String create(@Valid @ModelAttribute("asset") Asset asset,
                         BindingResult binding,
                         Model model,
                         RedirectAttributes redirect) {
        if (assets.existsByAssetTag(asset.getAssetTag())) {
            binding.rejectValue("assetTag", "duplicate", "المعرف الفريد مستخدم من قبل — لا تكرار (FR-048)");
        }
        if (binding.hasErrors()) {
            model.addAttribute("categories", categories.findAll());
            model.addAttribute("locations", locations.findAll());
            return "assets/form";
        }
        Asset saved = assets.save(asset);
        redirect.addFlashAttribute("notice", "تم تسجيل الأصل بنجاح");
        return "redirect:/assets/" + saved.getId();
    }

    /** قوائم النماذج: التصنيفات والمواقع متاحة لكل نماذج الأصول. */
    @ModelAttribute("allCategories")
    public List<AssetCategory> allCategories() {
        return categories.findAll();
    }

    @ModelAttribute("allLocations")
    public List<AssetLocation> allLocations() {
        return locations.findAll();
    }
}
