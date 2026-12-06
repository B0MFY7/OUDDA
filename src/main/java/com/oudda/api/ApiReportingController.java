package com.oudda.api;

import com.oudda.model.Inventory;
import com.oudda.service.ExportService;
import com.oudda.service.InventoryService;
import com.oudda.service.ReportService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * API الجرد والتقارير والتوثيق — DR-077…DR-083 (الدفعة 7).
 * التقارير عبر API تُعاد JSON (صفوفاً) — ملفات PDF/Excel/CSV تبقى
 * من مسارات الويب نفسها (FR-206) بلا ازدواجية توليد.
 */
@RestController
@RequestMapping("/api/v1")
public class ApiReportingController {

    private final InventoryService inventories;
    private final ReportService reports;

    public ApiReportingController(InventoryService inventories, ReportService reports) {
        this.inventories = inventories;
        this.reports = reports;
    }

    @GetMapping("/inventories")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Map<String, Object> listInventories() {
        List<Map<String, Object>> data = inventories.listAll().stream()
                .map(inv -> Map.<String, Object>of(
                        "id", inv.getId(),
                        "name", inv.getName(),
                        "status", inv.getStatus().name(),
                        "location", inv.getLocation() == null ? null : inv.getLocation().getName(),
                        "results", inv.getResults() == null ? "" : inv.getResults()))
                .toList();
        return Map.of("data", data, "total", data.size());
    }

    @GetMapping("/inventories/{id}")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Map<String, Object> getInventory(@PathVariable Long id) {
        Inventory inventory = inventories.get(id);
        InventoryService.InventorySummary summary = inventories.summary(inventory);
        return Map.of(
                "id", inventory.getId(),
                "name", inventory.getName(),
                "status", inventory.getStatus().name(),
                "expected", summary.expected(),
                "found", summary.found(),
                "missing", summary.missing(),
                "discovered", summary.discovered(),
                "items", inventories.itemsFor(inventory).stream()
                        .map(item -> Map.<String, Object>of(
                                "assetTag", item.getAsset() == null ? null : item.getAsset().getAssetTag(),
                                "result", item.getResult().name()))
                        .toList());
    }

    /** تقرير كامل JSON — مفاتيح التقارير التسعة نفسها في ReportService. */
    @GetMapping("/reports/{key}")
    @PreAuthorize("hasAuthority('REPORTDASHBOARDVIEW')")
    public Map<String, Object> report(@PathVariable String key,
                                      @RequestParam(required = false) Long assetId) {
        ExportService.ReportTable table = reports.report(key, assetId);
        return Map.of("title", table.title(), "headers", table.headers(), "rows", table.rows());
    }

    /** توثيق الـAPI (DR-078): مسارات/مدخلات/مخرجات/رموز استجابة/أخطاء. */
    @GetMapping("/openapi.json")
    public Map<String, Object> openApi() {
        Map<String, Object> paths = new java.util.LinkedHashMap<>();
        paths.put("/assets", Map.of("get", Map.of("summary", "قائمة الأصول (ASSET_VIEW)"),
                "post", Map.of("summary", "إنشاء أصل (ASSET_CREATE)")));
        paths.put("/assets/{id}", Map.of("get", Map.of("summary", "أصل واحد (ASSET_VIEW)")));
        paths.put("/assets/{id}/qr", Map.of("get", Map.of("summary", "رمز QR للأصل (QR_VIEW)")));
        paths.put("/borrowings", Map.of("get", Map.of("summary", "طلبات الاستعارة (BORROWING_VIEW)"),
                "post", Map.of("summary", "طلب استعارة جديد (BORROWING_CREATE)")));
        paths.put("/borrowings/{id}/approve", Map.of("post", Map.of("summary", "اعتماد طلب (BORROWING_APPROVE)")));
        paths.put("/borrowings/{id}/reject", Map.of("post", Map.of("summary", "رفض طلب (BORROWING_REJECT)")));
        paths.put("/borrowings/{id}/cancel", Map.of("post", Map.of("summary", "إلغاء طلب (BORROWING_CANCEL)")));
        paths.put("/borrowings/records/{id}/return", Map.of("post", Map.of("summary", "إرجاع إعارة (BORROWING_RETURN)")));
        paths.put("/maintenance", Map.of("get", Map.of("summary", "بلاغات الصيانة (MAINTENANCE_VIEW)"),
                "post", Map.of("summary", "بلاغ عطل جديد (MAINTENANCE_CREATE)")));
        paths.put("/maintenance/{id}/assign", Map.of("post", Map.of("summary", "إسناد صيانة (MAINTENANCE_ASSIGN)")));
        paths.put("/notifications", Map.of("get", Map.of("summary", "إشعارات المستخدم (NOTIFICATION_VIEW)")));
        paths.put("/inventories", Map.of("get", Map.of("summary", "عمليات الجرد (ASSET_VIEW)")));
        paths.put("/reports/{key}", Map.of("get", Map.of("summary", "تقرير JSON (REPORTDASHBOARDVIEW)")));
        return Map.of(
                "openapi", "3.0.0",
                "info", Map.of("title", "OUDDA API", "version", "1.0.0",
                        "description", "واجهة برمجة تطبيقات نظام عُدّة لإدارة الأصول — الإصدار الأول (v1)"),
                "servers", List.of(Map.of("url", "/api/v1")),
                "security", List.of(Map.of("basicAuth", List.of())),
                "components", Map.of("securitySchemes",
                        Map.of("basicAuth", Map.of("type", "http", "scheme", "basic"))),
                "paths", paths,
                "rateLimit", "100 طلب في الدقيقة لكل مستخدم — بعدها 429 مع Retry-After: 60",
                "errors", Map.of("BAD_REQUEST", 400, "FORBIDDEN", 403, "CONFLICT", 409,
                        "RATE_LIMITED", 429, "INTERNAL_ERROR", 500));
    }
}
