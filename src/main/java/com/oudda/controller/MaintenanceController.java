package com.oudda.controller;

import com.oudda.model.Asset;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetRepository;
import com.oudda.service.AttachmentService;
import com.oudda.service.HistoryService;
import com.oudda.service.InspectionService;
import com.oudda.service.MaintenanceService;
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

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;

/**
 * بلاغات الأعطال وطلبات الصيانة — §3.13 (FR-134…FR-154)، الدفعة 2.
 * كل مسار محكوم بصلاحيته على مستوى الخادم (NFR-011)؛ وقواعد
 * «للفني المسند وحده» و«المسند فني فعلاً» تُفحص في MaintenanceService.
 * المرفقات (FR-136/149) من الدفعة 3 — لا زر رفع هنا.
 */
@Controller
@RequestMapping("/maintenance")
public class MaintenanceController {

    /** نموذج بلاغ عطل / طلب صيانة (FR-134/135/139). */
    @Getter
    @Setter
    public static class MaintenanceForm {
        @NotNull(message = "الأصل إلزامي")
        public Long assetId;
        @NotBlank(message = "عنوان البلاغ إلزامي")
        public String title;
        @NotBlank(message = "وصف العطل إلزامي")
        public String description;
        public String issueType;
        public MaintenanceRequest.Priority priority = MaintenanceRequest.Priority.MEDIUM;
    }

    /** نموذج إكمال الصيانة (FR-143…FR-148/150) — الإجراء والنتيجة إلزاميان. */
    @Getter
    @Setter
    public static class MaintenanceCompleteForm {
        @NotBlank(message = "إجراءات الإصلاح إلزامية — لا إغلاق بلا توثيق (FR-154)")
        public String actionTaken;
        public String partsUsed;
        public BigDecimal cost;
        public String currency;
        @NotBlank(message = "نتيجة الصيانة إلزامية (FR-148)")
        public String result;
        @NotBlank(message = "الحالة النهائية للأصل إلزامية (FR-150)")
        public String finalCondition;
        public String notes;
    }

    private final MaintenanceService maintenance;
    private final InspectionService inspections;
    private final AssetRepository assets;
    private final HistoryService history;
    private final AttachmentService attachments;

    public MaintenanceController(MaintenanceService maintenance,
                                 InspectionService inspections,
                                 AssetRepository assets,
                                 HistoryService history,
                                 AttachmentService attachments) {
        this.maintenance = maintenance;
        this.inspections = inspections;
        this.assets = assets;
        this.history = history;
        this.attachments = attachments;
    }

    private User actor(Principal principal) {
        return maintenance.loadUser(principal.getName());
    }

    /** قائمة طلبات الصيانة (FR-140) — حسب الصلاحية والحالة والمسؤول. */
    @GetMapping
    @PreAuthorize("hasAuthority('MAINTENANCE_VIEW')")
    public String list(@RequestParam(required = false) MaintenanceRequest.MaintenanceStatus status,
                       Model model, Principal principal) {
        User user = actor(principal);
        model.addAttribute("requests", maintenance.listRequests(user, status));
        model.addAttribute("statuses", MaintenanceRequest.MaintenanceStatus.values());
        model.addAttribute("selectedStatus", status);
        return "maintenance/list";
    }

    /** صفحة عرض بلاغ/طلب صيانة كامل (FR-140/153): الأصل والمُبلِّغ والفني والأولوية والسجلات. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('MAINTENANCE_VIEW')")
    public String show(@PathVariable Long id, Model model, Principal principal) {
        User user = actor(principal);
        MaintenanceRequest request = maintenance.getRequest(id);
        try {
            maintenance.requireCanViewRequest(user, request);
        } catch (IllegalStateException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("requests", maintenance.listRequests(user, null));
            model.addAttribute("statuses", MaintenanceRequest.MaintenanceStatus.values());
            return "maintenance/list";
        }
        model.addAttribute("request", request);
        model.addAttribute("records", maintenance.recordsForRequest(request));
        model.addAttribute("inspections",
                inspections.inspectionsForMaintenanceRequest(request.getId()));
        model.addAttribute("technicians", maintenance.technicians());
        model.addAttribute("finalConditions", List.of("EXCELLENT", "GOOD", "FAIR", "POOR", "DAMAGED"));
        if (user.hasPermission("HISTORY_VIEW")) {
            model.addAttribute("assetHistory", history.historyForAsset(request.getAsset().getId()));
        }
        // المرفقات (FR-222…228) — الدفعة 3: صور العطل وفواتير الإصلاح.
        model.addAttribute("attachments", attachments.listFor("MAINTENANCE_REQUEST", id));
        model.addAttribute("attachableType", "MAINTENANCE_REQUEST");
        model.addAttribute("attachableId", id);
        model.addAttribute("attachmentReturnTo", "/maintenance/" + id);
        model.addAttribute("canUploadAttachment",
                attachments.canUpload(user.getEmail(), "MAINTENANCE_REQUEST", id));
        return "maintenance/show";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('MAINTENANCE_CREATE')")
    public String newForm(@RequestParam(required = false) Long assetId, Model model) {
        MaintenanceForm form = new MaintenanceForm();
        form.setAssetId(assetId);
        model.addAttribute("form", form);
        model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
        model.addAttribute("priorities", MaintenanceRequest.Priority.values());
        return "maintenance/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('MAINTENANCE_CREATE')")
    public String create(@Valid @ModelAttribute("form") MaintenanceForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("priorities", MaintenanceRequest.Priority.values());
            return "maintenance/form";
        }
        try {
            MaintenanceRequest saved = maintenance.createReport(principal.getName(),
                    form.getAssetId(), form.getTitle(), form.getDescription(),
                    form.getIssueType(), form.getPriority());
            redirect.addFlashAttribute("notice", "تم تسجيل بلاغ العطل بنجاح");
            return "redirect:/maintenance/" + saved.getId();
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("assetId", "invalid", e.getMessage());
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("priorities", MaintenanceRequest.Priority.values());
            return "maintenance/form";
        }
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasAuthority('MAINTENANCE_UPDATE')")
    public String editForm(@PathVariable Long id, Model model) {
        MaintenanceRequest request = maintenance.getRequest(id);
        MaintenanceForm form = new MaintenanceForm();
        form.setAssetId(request.getAsset().getId());
        form.setTitle(request.getTitle());
        form.setDescription(request.getDescription());
        form.setIssueType(request.getIssueType());
        form.setPriority(request.getPriority());
        model.addAttribute("form", form);
        model.addAttribute("request", request);
        model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
        model.addAttribute("priorities", MaintenanceRequest.Priority.values());
        return "maintenance/edit";
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasAuthority('MAINTENANCE_UPDATE')")
    public String update(@PathVariable Long id,
                         @Valid @ModelAttribute("form") MaintenanceForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("request", maintenance.getRequest(id));
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("priorities", MaintenanceRequest.Priority.values());
            return "maintenance/edit";
        }
        try {
            maintenance.updateReport(principal.getName(), id, form.getTitle(),
                    form.getDescription(), form.getIssueType(), form.getPriority());
            redirect.addFlashAttribute("notice", "تم تعديل بلاغ الصيانة بنجاح");
            return "redirect:/maintenance/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("title", "invalid", e.getMessage());
            model.addAttribute("request", maintenance.getRequest(id));
            model.addAttribute("assets", assets.findByStatusNotOrderByNameAsc(Asset.AssetStatus.RETIRED));
            model.addAttribute("priorities", MaintenanceRequest.Priority.values());
            return "maintenance/edit";
        }
    }

    /** إسناد طلب الصيانة إلى فني (FR-141). */
    @PostMapping("/{id}/assign")
    @PreAuthorize("hasAuthority('MAINTENANCE_ASSIGN')")
    public String assign(@PathVariable Long id, @RequestParam Long technicianId,
                         Principal principal, RedirectAttributes redirect) {
        try {
            maintenance.assign(principal.getName(), id, technicianId);
            redirect.addFlashAttribute("notice", "تم إسناد طلب الصيانة إلى الفني بنجاح");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }

    /** رفض بلاغ غير صحيح (FR-142). */
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('MAINTENANCE_ASSIGN')")
    public String reject(@PathVariable Long id, @RequestParam String reason,
                         Principal principal, RedirectAttributes redirect) {
        try {
            maintenance.rejectReport(principal.getName(), id, reason);
            redirect.addFlashAttribute("notice", "تم رفض بلاغ الصيانة");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }

    /** بدء الصيانة (FR-142) — للفني المسند وحده. */
    @PostMapping("/{id}/start")
    @PreAuthorize("hasAuthority('MAINTENANCE_START')")
    public String start(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            maintenance.start(principal.getName(), id);
            redirect.addFlashAttribute("notice", "بدأت الصيانة — الأصل الآن تحت الصيانة");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }

    @GetMapping("/{id}/complete")
    @PreAuthorize("hasAuthority('MAINTENANCE_COMPLETE')")
    public String completeForm(@PathVariable Long id, Model model) {
        model.addAttribute("form", new MaintenanceCompleteForm());
        model.addAttribute("request", maintenance.getRequest(id));
        model.addAttribute("finalConditions", List.of("EXCELLENT", "GOOD", "FAIR", "POOR", "DAMAGED"));
        return "maintenance/complete";
    }

    /** إكمال الصيانة بتوثيق الإصلاح (FR-144…FR-148/150). */
    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAuthority('MAINTENANCE_COMPLETE')")
    public String complete(@PathVariable Long id,
                           @Valid @ModelAttribute("form") MaintenanceCompleteForm form,
                           BindingResult binding, Model model,
                           Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("request", maintenance.getRequest(id));
            model.addAttribute("finalConditions", List.of("EXCELLENT", "GOOD", "FAIR", "POOR", "DAMAGED"));
            return "maintenance/complete";
        }
        try {
            maintenance.complete(principal.getName(), id, form.getActionTaken(),
                    form.getPartsUsed(), form.getCost(), form.getCurrency(),
                    form.getResult(), form.getFinalCondition(), form.getNotes());
            redirect.addFlashAttribute("notice", "تم إكمال الصيانة وتوثيقها — بانتظار مراجعة النتيجة");
            return "redirect:/maintenance/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("actionTaken", "invalid", e.getMessage());
            model.addAttribute("request", maintenance.getRequest(id));
            model.addAttribute("finalConditions", List.of("EXCELLENT", "GOOD", "FAIR", "POOR", "DAMAGED"));
            return "maintenance/complete";
        }
    }

    /** مراجعة نتيجة الصيانة: قبول (يعيد الأصل للخدمة) أو رفض (FR-151/152). */
    @PostMapping("/{id}/review")
    @PreAuthorize("hasAuthority('MAINTENANCE_REVIEW')")
    public String review(@PathVariable Long id, @RequestParam boolean approve,
                         @RequestParam(required = false) String reviewNotes,
                         Principal principal, RedirectAttributes redirect) {
        try {
            maintenance.review(principal.getName(), id, approve, reviewNotes);
            redirect.addFlashAttribute("notice",
                    approve ? "تم قبول نتيجة الصيانة وإعادة الأصل للخدمة" : "تم رفض النتيجة وعاد الطلب قيد التنفيذ");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }
}
