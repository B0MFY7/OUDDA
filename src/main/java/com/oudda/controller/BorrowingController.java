package com.oudda.controller;

import com.oudda.model.Asset;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import com.oudda.repository.AssetRepository;
import com.oudda.service.AttachmentService;
import com.oudda.service.BorrowingService;
import com.oudda.service.HistoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;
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
import java.time.LocalDate;
import java.util.List;

/**
 * طلبات الاستعارة والإعارة — §3.9–§3.11 (FR-086…FR-124)، الدفعة 2.
 * كل مسار محكوم بصلاحيته على مستوى الخادم (NFR-011)، وقواعد الملكية
 * (صاحب الطلب / المستعير) تُفحص في BorrowingService لا في القالب فقط.
 * التمديد FR-100 والإلغاء FR-098 (أرقام نص SRS — انظر BorrowingService).
 */
@Controller
@RequestMapping("/borrowings")
public class BorrowingController {

    /** نموذج طلب استعارة جديد (FR-088). */
    @Getter
    @Setter
    public static class BorrowingForm {
        @NotNull(message = "الأصل إلزامي")
        public Long assetId;
        @NotNull(message = "تاريخ الاستلام إلزامي")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        public LocalDate startDate;
        @NotNull(message = "موعد الإرجاع المتوقع إلزامي")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        public LocalDate dueDate;
        @NotBlank(message = "الغرض من الاستعارة إلزامي")
        public String purpose;
        public String notes;
    }

    /** نموذج تعديل طلب قبل الاعتماد (FR-099) — الأصل ثابت. */
    @Getter
    @Setter
    public static class BorrowingEditForm {
        @NotNull(message = "تاريخ الاستلام إلزامي")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        public LocalDate startDate;
        @NotNull(message = "موعد الإرجاع المتوقع إلزامي")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        public LocalDate dueDate;
        @NotBlank(message = "الغرض من الاستعارة إلزامي")
        public String purpose;
        public String notes;
    }

    private final BorrowingService borrowing;
    private final AssetRepository assets;
    private final HistoryService history;
    private final AttachmentService attachments;

    public BorrowingController(BorrowingService borrowing, AssetRepository assets,
                               HistoryService history, AttachmentService attachments) {
        this.borrowing = borrowing;
        this.assets = assets;
        this.history = history;
        this.attachments = attachments;
    }

    private User actor(Principal principal) {
        return borrowing.loadUser(principal.getName());
    }

    /** قائمة الطلبات (FR-092/101) — حسب نطاق المستخدم (الكل أو طلباته). */
    @GetMapping
    @PreAuthorize("hasAuthority('BORROWING_VIEW')")
    public String list(@RequestParam(required = false) BorrowingRequest.RequestStatus status,
                       Model model, Principal principal) {
        User user = actor(principal);
        model.addAttribute("requests", borrowing.listRequests(user, status));
        model.addAttribute("statuses", BorrowingRequest.RequestStatus.values());
        model.addAttribute("selectedStatus", status);
        return "borrowings/list";
    }

    /** صفحة عرض طلب استعارة كامل (FR-092/102): الحالة والأصل والمستعير والتواريخ والسجل. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('BORROWING_VIEW')")
    public String show(@PathVariable Long id, Model model, Principal principal) {
        User user = actor(principal);
        BorrowingRequest request = borrowing.getRequest(id);
        try {
            borrowing.requireCanViewRequest(user, request);
        } catch (IllegalStateException e) {
            // لا يرى الموظف طلب غيره — يُعاد إلى القائمة مع رسالة (عقد الدفعة 2).
            model.addAttribute("error", e.getMessage());
            model.addAttribute("requests", borrowing.listRequests(user, null));
            model.addAttribute("statuses", BorrowingRequest.RequestStatus.values());
            return "borrowings/list";
        }
        BorrowingRecord record = borrowing.recordForRequest(request);
        model.addAttribute("request", request);
        model.addAttribute("record", record);
        model.addAttribute("extensions", record == null
                ? List.of() : borrowing.extensionsForRecord(record));
        model.addAttribute("returnConditions", BorrowingService.RETURN_CONDITIONS);
        if (user.hasPermission("HISTORY_VIEW")) {
            model.addAttribute("assetHistory", history.historyForAsset(request.getAsset().getId()));
        }
        // المرفقات (FR-222…228) — الدفعة 3: مستندات الطلب المرفقة.
        model.addAttribute("attachments", attachments.listFor("BORROWING_REQUEST", id));
        model.addAttribute("attachableType", "BORROWING_REQUEST");
        model.addAttribute("attachableId", id);
        model.addAttribute("attachmentReturnTo", "/borrowings/" + id);
        model.addAttribute("canUploadAttachment",
                attachments.canUpload(user.getEmail(), "BORROWING_REQUEST", id));
        return "borrowings/show";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('BORROWING_CREATE')")
    public String newForm(@RequestParam(required = false) Long assetId, Model model) {
        BorrowingForm form = new BorrowingForm();
        form.setAssetId(assetId);
        form.setStartDate(LocalDate.now());
        form.setDueDate(LocalDate.now().plusDays(7));
        model.addAttribute("form", form);
        model.addAttribute("assets", assets.findByStatusOrderByNameAsc(Asset.AssetStatus.AVAILABLE));
        return "borrowings/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('BORROWING_CREATE')")
    public String create(@Valid @ModelAttribute("form") BorrowingForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("assets", assets.findByStatusOrderByNameAsc(Asset.AssetStatus.AVAILABLE));
            return "borrowings/form";
        }
        try {
            BorrowingRequest saved = borrowing.createRequest(principal.getName(),
                    form.getAssetId(), form.getStartDate(), form.getDueDate(),
                    form.getPurpose(), form.getNotes());
            redirect.addFlashAttribute("notice", "تم تقديم طلب الاستعارة بنجاح — بانتظار الاعتماد");
            return "redirect:/borrowings/" + saved.getId();
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("assetId", "invalid", e.getMessage());
            model.addAttribute("assets", assets.findByStatusOrderByNameAsc(Asset.AssetStatus.AVAILABLE));
            return "borrowings/form";
        }
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasAuthority('BORROWING_CREATE')")
    public String editForm(@PathVariable Long id, Model model, Principal principal) {
        BorrowingRequest request = borrowing.getRequest(id);
        BorrowingEditForm form = new BorrowingEditForm();
        form.setStartDate(request.getStartDate());
        form.setDueDate(request.getDueDate());
        form.setPurpose(request.getPurpose());
        form.setNotes(request.getNotes());
        model.addAttribute("form", form);
        model.addAttribute("request", request);
        return "borrowings/edit";
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasAuthority('BORROWING_CREATE')")
    public String update(@PathVariable Long id,
                         @Valid @ModelAttribute("form") BorrowingEditForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("request", borrowing.getRequest(id));
            return "borrowings/edit";
        }
        try {
            borrowing.updateRequest(principal.getName(), id,
                    form.getStartDate(), form.getDueDate(), form.getPurpose(), form.getNotes());
            redirect.addFlashAttribute("notice", "تم تعديل طلب الاستعارة بنجاح");
            return "redirect:/borrowings/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            binding.rejectValue("dueDate", "invalid", e.getMessage());
            model.addAttribute("request", borrowing.getRequest(id));
            return "borrowings/edit";
        }
    }

    /** اعتماد طلب (FR-095). */
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('BORROWING_APPROVE')")
    public String approve(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            borrowing.approve(principal.getName(), id);
            redirect.addFlashAttribute("notice", "تم اعتماد طلب الاستعارة بنجاح");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/borrowings/" + id;
    }

    /** رفض طلب مع سبب إلزامي (FR-096). */
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('BORROWING_REJECT')")
    public String reject(@PathVariable Long id, @RequestParam String reason,
                         Principal principal, RedirectAttributes redirect) {
        try {
            borrowing.reject(principal.getName(), id, reason);
            redirect.addFlashAttribute("notice", "تم رفض طلب الاستعارة");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/borrowings/" + id;
    }

    /** إلغاء طلب (FR-098). */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('BORROWING_CANCEL')")
    public String cancel(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            borrowing.cancel(principal.getName(), id);
            redirect.addFlashAttribute("notice", "تم إلغاء طلب الاستعارة");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/borrowings/" + id;
    }

    /** تسليم الأصل للمستعير (FR-106…FR-113). */
    @PostMapping("/{id}/issue")
    @PreAuthorize("hasAuthority('BORROWING_ISSUE')")
    public String issue(@PathVariable Long id,
                        @RequestParam(defaultValue = "GOOD") String checkoutCondition,
                        @RequestParam(required = false) String notes,
                        Principal principal, RedirectAttributes redirect) {
        try {
            borrowing.issue(principal.getName(), id, checkoutCondition, notes);
            redirect.addFlashAttribute("notice", "تم تسليم الأصل للمستعير بنجاح");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/borrowings/" + id;
    }

    /** إرجاع الأصل (FR-114…FR-124) — بنتيجة من قيم FR-120 الخمس. */
    @PostMapping("/records/{recordId}/return")
    @PreAuthorize("hasAuthority('BORROWING_RETURN')")
    public String returnAsset(@PathVariable Long recordId,
                              @RequestParam String returnCondition,
                              @RequestParam(required = false) String notes,
                              Principal principal, RedirectAttributes redirect) {
        String back = "/borrowings";
        try {
            BorrowingRecord record = borrowing.returnAsset(principal.getName(), recordId,
                    returnCondition, notes);
            redirect.addFlashAttribute("notice",
                    "تم تسجيل إرجاع الأصل — النتيجة: " + record.getReturnConditionLabel());
            if (record.getRequest() != null) {
                back = "/borrowings/" + record.getRequest().getId();
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }

    /** طلب تمديد إعارة نشطة (FR-100). */
    @PostMapping("/records/{recordId}/extensions")
    @PreAuthorize("hasAuthority('BORROWING_EXTEND')")
    public String requestExtension(@PathVariable Long recordId,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate newDueDate,
                                   @RequestParam(required = false) String reason,
                                   Principal principal, RedirectAttributes redirect) {
        String back = "/borrowings";
        try {
            com.oudda.model.BorrowingExtension extension = borrowing.requestExtension(
                    principal.getName(), recordId, newDueDate, reason);
            redirect.addFlashAttribute("notice", "تم تقديم طلب التمديد — بانتظار قرار الاعتماد");
            if (extension.getBorrowingRecord() != null
                    && extension.getBorrowingRecord().getRequest() != null) {
                back = "/borrowings/" + extension.getBorrowingRecord().getRequest().getId();
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }

    /** قرار التمديد: اعتماد أو رفض (FR-100 — الموافقة عند الاشتراط). */
    @PostMapping("/extensions/{extensionId}/decide")
    @PreAuthorize("hasAuthority('BORROWING_EXTEND') and hasAuthority('BORROWING_APPROVE')")
    public String decideExtension(@PathVariable Long extensionId,
                                  @RequestParam boolean approve,
                                  @RequestParam(required = false) String rejectionReason,
                                  Principal principal, RedirectAttributes redirect) {
        String back = "/borrowings";
        try {
            com.oudda.model.BorrowingExtension extension = borrowing.decideExtension(
                    principal.getName(), extensionId, approve, rejectionReason);
            redirect.addFlashAttribute("notice",
                    approve ? "تم اعتماد التمديد وتحديث موعد الإرجاع المتوقع" : "تم رفض طلب التمديد");
            if (extension.getBorrowingRecord() != null
                    && extension.getBorrowingRecord().getRequest() != null) {
                back = "/borrowings/" + extension.getBorrowingRecord().getRequest().getId();
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + back;
    }
}
