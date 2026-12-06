package com.oudda.controller;

import com.oudda.model.Inventory;
import com.oudda.model.InventoryItem;
import com.oudda.model.User;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.service.ExportService;
import com.oudda.service.InventoryService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * الجرد — واجهات ويب (الدفعة 4): إنشاء/بدء/مسح QR داخل الشاشة/تعليم
 * مفقود/إكمال/اعتماد رسمي/تصدير فروقات.
 * الصلاحيات على مستوى الخادم (NFR-011) — العرض ASSET_VIEW، والتنفيذ
 * والاعتماد يفحصهما InventoryService (ASSET_TRANSFER/ASSET_UPDATE).
 */
@Controller
@RequestMapping("/inventories")
public class InventoryController {

    private final InventoryService inventories;
    private final AssetLocationRepository locations;
    private final ExportService exportService;

    public InventoryController(InventoryService inventories,
                               AssetLocationRepository locations,
                               ExportService exportService) {
        this.inventories = inventories;
        this.locations = locations;
        this.exportService = exportService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public String list(Model model) {
        model.addAttribute("inventories", inventories.listAll());
        return "inventories/list";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('ASSET_TRANSFER') or hasAuthority('ASSET_UPDATE')")
    public String newForm(Model model) {
        model.addAttribute("locations", locations.findAll());
        return "inventories/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ASSET_TRANSFER') or hasAuthority('ASSET_UPDATE')")
    public String create(@RequestParam String name,
                         @RequestParam(required = false) Long locationId,
                         @RequestParam(required = false) LocalDate startDate,
                         @RequestParam(required = false) LocalDate endDate,
                         @RequestParam(required = false) String notes,
                         Principal principal, Model model) {
        try {
            Inventory inventory = inventories.create(principal.getName(), name, locationId,
                    startDate, endDate, notes);
            return "redirect:/inventories/" + inventory.getId();
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("locations", locations.findAll());
            return "inventories/form";
        }
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public String show(@PathVariable Long id, Model model, Principal principal) {
        Inventory inventory = inventories.get(id);
        User actor = inventories.loadUser(principal.getName());
        model.addAttribute("inventory", inventory);
        model.addAttribute("items", inventories.itemsFor(inventory));
        model.addAttribute("expected", inventories.expectedAssets(inventory));
        model.addAttribute("summary", inventories.summary(inventory));
        model.addAttribute("canExecute", InventoryService.canExecute(actor));
        model.addAttribute("canApprove", InventoryService.canApprove(actor));
        return "inventories/show";
    }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAuthority('ASSET_TRANSFER') or hasAuthority('ASSET_UPDATE')")
    public String start(@PathVariable Long id, Principal principal, Model model) {
        try {
            inventories.start(principal.getName(), id);
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            return show(id, model, principal);
        }
        return "redirect:/inventories/" + id;
    }

    @PostMapping("/{id}/scan")
    @PreAuthorize("hasAuthority('ASSET_TRANSFER') or hasAuthority('ASSET_UPDATE')")
    public String scan(@PathVariable Long id, @RequestParam String code,
                       Principal principal, Model model) {
        try {
            InventoryItem item = inventories.scan(principal.getName(), id, code);
            model.addAttribute("notice", "سُجّل: "
                    + (item.getAsset() != null ? item.getAsset().getAssetTag() : "")
                    + " — " + InventoryService.resultLabel(item.getResult()));
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return show(id, model, principal);
    }

    @PostMapping("/{id}/mark-missing")
    @PreAuthorize("hasAuthority('ASSET_TRANSFER') or hasAuthority('ASSET_UPDATE')")
    public String markMissing(@PathVariable Long id, @RequestParam Long assetId,
                              @RequestParam(required = false) String notes,
                              Principal principal, Model model) {
        try {
            inventories.markMissing(principal.getName(), id, assetId, notes);
            model.addAttribute("notice", "سُجّل الأصل مفقوداً");
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return show(id, model, principal);
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAuthority('ASSET_TRANSFER') or hasAuthority('ASSET_UPDATE')")
    public String complete(@PathVariable Long id, Principal principal, Model model) {
        try {
            inventories.complete(principal.getName(), id);
            model.addAttribute("notice", "اكتمل الجرد — راجع الفروقات ثم اعتمد النتائج");
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return show(id, model, principal);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('ASSET_UPDATE')")
    public String approve(@PathVariable Long id, Principal principal, Model model) {
        try {
            inventories.approve(principal.getName(), id);
            model.addAttribute("notice", "اعتُمدت نتائج الجرد وثُبّتت");
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return show(id, model, principal);
    }

    /** تصدير تقرير الفروقات (DR-066) — CSV/Excel/PDF. */
    @GetMapping("/{id}/export")
    @PreAuthorize("hasAuthority('REPORT_EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable Long id,
                                         @RequestParam(defaultValue = "csv") String format) {
        Inventory inventory = inventories.get(id);
        List<List<String>> rows = new ArrayList<>();
        for (InventoryItem item : inventories.itemsFor(inventory)) {
            rows.add(List.of(
                    item.getAsset() == null ? "—" : item.getAsset().getAssetTag(),
                    item.getAsset() == null ? "—" : item.getAsset().getName(),
                    InventoryService.resultLabel(item.getResult()),
                    item.getNotes() == null ? "" : item.getNotes()));
        }
        ExportService.ReportTable table = new ExportService.ReportTable(
                "تقرير فروقات الجرد — " + inventory.getName(),
                List.of("معرف الأصل", "الأصل", "النتيجة", "ملاحظات"), rows);
        ExportService.Format parsed = ExportService.parseFormat(format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"inventory-" + id + "-diff."
                                + ExportService.fileExtension(parsed) + "\"")
                .contentType(MediaType.parseMediaType(ExportService.contentType(parsed)))
                .body(exportService.export(table, parsed));
    }
}
