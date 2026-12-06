package com.oudda.controller;

import com.oudda.service.ExportService;
import com.oudda.service.ReportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * التقارير — §3.17 (FR-194…FR-207)، الدفعة 4: صفحة فهرس التقارير
 * التسعة + عرض كل تقرير + تصديره PDF/Excel/CSV (FR-206) حسب الصلاحية.
 * تقرير دورة الحياة يتطلب ASSET_VIEW أو HISTORY_VIEW مع تحديد الأصل.
 */
@Controller
@RequestMapping("/reports")
public class ReportController {

    private final ReportService reports;
    private final ExportService exportService;

    public ReportController(ReportService reports, ExportService exportService) {
        this.reports = reports;
        this.exportService = exportService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('REPORTDASHBOARDVIEW')")
    public String index(Model model) {
        model.addAttribute("reportKeys", ReportService.REPORT_KEYS);
        model.addAttribute("reportTitles", ReportService.REPORT_TITLES);
        return "reports/index";
    }

    @GetMapping("/{key}")
    @PreAuthorize("hasAuthority('REPORTDASHBOARDVIEW')")
    public String show(@PathVariable String key,
                       @RequestParam(required = false) Long assetId,
                       Model model) {
        try {
            ExportService.ReportTable table = reports.report(key, assetId);
            model.addAttribute("table", table);
            model.addAttribute("key", key);
            return "reports/show";
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("reportKeys", ReportService.REPORT_KEYS);
            model.addAttribute("reportTitles", ReportService.REPORT_TITLES);
            return "reports/index";
        }
    }

    @GetMapping("/{key}/export")
    @PreAuthorize("hasAuthority('REPORT_EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable String key,
                                         @RequestParam(defaultValue = "csv") String format,
                                         @RequestParam(required = false) Long assetId) {
        ExportService.ReportTable table = reports.report(key, assetId);
        ExportService.Format parsed = ExportService.parseFormat(format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"report-" + key + "."
                                + ExportService.fileExtension(parsed) + "\"")
                .contentType(MediaType.parseMediaType(ExportService.contentType(parsed)))
                .body(exportService.export(table, parsed));
    }
}
