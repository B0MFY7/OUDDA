package com.oudda.controller;

import com.oudda.model.ActivityLog;
import com.oudda.model.User;
import com.oudda.service.AuditQueryService;
import com.oudda.service.ExportService;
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

/**
 * التدقيق — §3.16 (FR-182…FR-193)، الدفعة 6: عرض السجل وبحثه، تفاصيل
 * التغيير، ملاحظات المراجع، تقرير التدقيق وتصديره. بلا أي مسار تعديل
 * أو حذف للسجل — حماية سجلات التدقيق (FR-190) مطبقة بغياب المسار نفسه.
 */
@Controller
@RequestMapping("/admin/audit")
public class AuditController {

    private final AuditQueryService audit;
    private final ExportService exportService;

    public AuditController(AuditQueryService audit, ExportService exportService) {
        this.audit = audit;
        this.exportService = exportService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDITLOGVIEW')")
    public String list(@RequestParam(defaultValue = "") String q,
                       @RequestParam(defaultValue = "0") int page,
                       Model model) {
        model.addAttribute("logs", audit.search(q, page));
        model.addAttribute("q", q);
        return "admin/audit-list";
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('AUDITLOGVIEW')")
    public String show(@PathVariable Long id, Model model) {
        ActivityLog log = audit.getLog(id);
        model.addAttribute("log", log);
        model.addAttribute("notes", audit.notesForLog(log));
        return "admin/audit-show";
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAuthority('AUDITNOTECREATE')")
    public String addNote(@PathVariable Long id,
                          @RequestParam String note,
                          Principal principal, Model model) {
        try {
            User author = audit.loadUser(principal.getName());
            audit.addNote(author, id, null, null, note);
            model.addAttribute("notice", "حُفظت الملاحظة");
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return show(id, model);
    }

    @GetMapping("/report")
    @PreAuthorize("hasAuthority('AUDITREPORTVIEW')")
    public String report(Model model) {
        model.addAttribute("actionCounts", audit.actionCounts());
        return "admin/audit-report";
    }

    @GetMapping("/report/export")
    @PreAuthorize("hasAuthority('AUDITREPORTEXPORT')")
    public ResponseEntity<byte[]> exportReport(@RequestParam(defaultValue = "csv") String format) {
        ExportService.ReportTable table = audit.auditReportTable();
        ExportService.Format parsed = ExportService.parseFormat(format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"audit-report." + ExportService.fileExtension(parsed) + "\"")
                .contentType(MediaType.parseMediaType(ExportService.contentType(parsed)))
                .body(exportService.export(table, parsed));
    }
}
