package com.oudda.controller;

import com.oudda.model.Asset;
import com.oudda.model.AssetInspection;
import com.oudda.model.User;
import com.oudda.repository.AssetRepository;
import com.oudda.service.AttachmentService;
import com.oudda.service.HistoryService;
import com.oudda.service.InspectionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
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

import java.security.Principal;

/**
 * الفحص والتقييم — §3.12 (FR-125…FR-133)، الدفعة 2.
 * كل مسار محكوم بصلاحيته على مستوى الخادم (NFR-011)؛ وقواعد
 * «مسودة فقط للتعديل» و«مقدَّم فقط للمراجعة» في InspectionService.
 * إرفاق الصور (FR-129) من الدفعة 3 — لا زر رفع هنا.
 */
@Controller
@RequestMapping("/inspections")
public class InspectionController {

    /** نموذج سجل فحص (FR-125…FR-130). */
    @Getter
    @Setter
    public static class InspectionForm {
        @NotNull(message = "الأصل إلزامي")
        public Long assetId;
        @NotNull(message = "نوع الفحص إلزامي")
        public AssetInspection.InspectionType inspectionType;
        @NotBlank(message = "الحالة المادية إلزامية")
        public String conditionStatus = "GOOD";
        @NotNull(message = "نتيجة الفحص إلزامية")
        public AssetInspection.InspectionResult result;
        public String notes;
        public Long borrowingRecordId;
        public Long maintenanceRequestId;
    }

    private final InspectionService inspections;
    private final AssetRepository assets;
    private final HistoryService history;
    private final AttachmentService attachments;

    public InspectionController(InspectionService inspections, AssetRepository assets,
                                HistoryService history, AttachmentService attachments) {
        this.inspections = inspections;
        this.assets = assets;
        this.history = history;
        this.attachments = attachments;
    }

    private User actor(Principal principal) {
        return inspections.loadUser(principal.getName());
    }

    /** قائمة الفحوصات (FR-132) — المراجِع والمدقق يريان الكل، وغيرهما فحوصاته. */
    @GetMapping
    @PreAuthorize("hasAuthority('INSPECTION_VIEW')")
    public String list(Model model, Principal principal) {
        model.addAttribute("inspections", inspections.listInspections(actor(principal)));
        return "inspections/list";
    }

    /** صفحة عرض فحص كامل: الأصل والفاحص والنوع والنتيجة والحالة والمراجعة. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('INSPECTION_VIEW')")
    public String show(@PathVariable Long id, Model model, Principal principal) {
        User user = actor(principal);
        AssetInspection inspection = inspections.getInspection(id);
        try {
            inspections.requireCanViewInspection(user, inspection);
        } catch (IllegalStateException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("inspections", inspections.listInspections(user));
            return "inspections/list";
        }
        model.addAttribute("inspection", inspection);
        if (user.hasPermission("HISTORY_VIEW")) {
            model.addAttribute("assetHistory", history.historyForAsset(inspection.getAsset().getId()));
        }
        // المرفقات (FR-222…228) — الدفعة 3: صور الفحص (FR-129).
        model.addAttribute("attachments", attachments.listFor("INSPECTION", id));
        model.addAttribute("attachableType", "INSPECTION");
        model.addAttribute("attachableId", id);
        model.addAttribute("attachmentReturnTo", "/inspections/" + id);
        model.addAttribute("canUploadAttachment",
                attachments.canUpload(user.getEmail(), "INSPECTION", id));
        return "inspections/show";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('INSPECTION_CREATE')")
    public String newForm(@RequestParam(required = false) Long assetId,
                          @RequestParam(required = false) Long borrowingRecordId,
                          @RequestParam(required = false) Long maintenanceRequestId,
                          Model model) {
        InspectionForm form = new InspectionForm();
        form.setAssetId(assetId);
        form.setBorrowingRecordId(borrowingRecordId);
        form.setMaintenanceRequestId(maintenanceRequestId);
        model.addAttribute("form", form);
        model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
        model.addAttribute("types", AssetInspection.InspectionType.values());
        model.addAttribute("results", AssetInspection.InspectionResult.values());
        model.addAttribute("conditions", InspectionService.CONDITION_STATUSES);
        return "inspections/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('INSPECTION_CREATE')")
    public String create(@Valid @ModelAttribute("form") InspectionForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("types", AssetInspection.InspectionType.values());
            model.addAttribute("results", AssetInspection.InspectionResult.values());
            model.addAttribute("conditions", InspectionService.CONDITION_STATUSES);
            return "inspections/form";
        }
        try {
            AssetInspection saved = inspections.create(principal.getName(),
                    form.getAssetId(), form.getInspectionType(), form.getConditionStatus(),
                    form.getResult(), form.getNotes(),
                    form.getBorrowingRecordId(), form.getMaintenanceRequestId());
            redirect.addFlashAttribute("notice", "تم تسجيل الفحص كمسودة — قدّمه للمراجعة متى اكتمل");
            return "redirect:/inspections/" + saved.getId();
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("assetId", "invalid", e.getMessage());
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("types", AssetInspection.InspectionType.values());
            model.addAttribute("results", AssetInspection.InspectionResult.values());
            model.addAttribute("conditions", InspectionService.CONDITION_STATUSES);
            return "inspections/form";
        }
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasAuthority('INSPECTION_UPDATE')")
    public String editForm(@PathVariable Long id, Model model) {
        AssetInspection inspection = inspections.getInspection(id);
        InspectionForm form = new InspectionForm();
        form.setAssetId(inspection.getAsset().getId());
        form.setInspectionType(inspection.getInspectionType());
        form.setConditionStatus(inspection.getConditionStatus());
        form.setResult(inspection.getResult());
        form.setNotes(inspection.getNotes());
        form.setBorrowingRecordId(inspection.getBorrowingRecord() == null
                ? null : inspection.getBorrowingRecord().getId());
        form.setMaintenanceRequestId(inspection.getMaintenanceRequest() == null
                ? null : inspection.getMaintenanceRequest().getId());
        model.addAttribute("form", form);
        model.addAttribute("inspection", inspection);
        model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
        model.addAttribute("types", AssetInspection.InspectionType.values());
        model.addAttribute("results", AssetInspection.InspectionResult.values());
        model.addAttribute("conditions", InspectionService.CONDITION_STATUSES);
        return "inspections/edit";
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasAuthority('INSPECTION_UPDATE')")
    public String update(@PathVariable Long id,
                         @Valid @ModelAttribute("form") InspectionForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("inspection", inspections.getInspection(id));
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("types", AssetInspection.InspectionType.values());
            model.addAttribute("results", AssetInspection.InspectionResult.values());
            model.addAttribute("conditions", InspectionService.CONDITION_STATUSES);
            return "inspections/edit";
        }
        try {
            inspections.update(principal.getName(), id, form.getInspectionType(),
                    form.getConditionStatus(), form.getResult(), form.getNotes());
            redirect.addFlashAttribute("notice", "تم تعديل سجل الفحص بنجاح");
            return "redirect:/inspections/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("result", "invalid", e.getMessage());
            model.addAttribute("inspection", inspections.getInspection(id));
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("types", AssetInspection.InspectionType.values());
            model.addAttribute("results", AssetInspection.InspectionResult.values());
            model.addAttribute("conditions", InspectionService.CONDITION_STATUSES);
            return "inspections/edit";
        }
    }

    /** تقديم الفحص للمراجعة. */
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('INSPECTION_SUBMIT')")
    public String submit(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            inspections.submit(principal.getName(), id);
            redirect.addFlashAttribute("notice", "تم تقديم الفحص للمراجعة");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/inspections/" + id;
    }

    /** مراجعة الفحص (FR-133) — تُحدَّث حالة الأصل تبعاً للنتيجة. */
    @PostMapping("/{id}/review")
    @PreAuthorize("hasAuthority('INSPECTION_REVIEW')")
    public String review(@PathVariable Long id,
                         @RequestParam(required = false) String reviewNotes,
                         Principal principal, RedirectAttributes redirect) {
        try {
            inspections.review(principal.getName(), id, reviewNotes);
            redirect.addFlashAttribute("notice", "تمت مراجعة الفحص وتحديث حالة الأصل تبعاً للنتيجة");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/inspections/" + id;
    }
}
