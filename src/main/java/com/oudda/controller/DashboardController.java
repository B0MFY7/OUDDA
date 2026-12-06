package com.oudda.controller;

import com.oudda.service.DashboardService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.security.Principal;

/**
 * لوحة التحكم — §3.5 (FR-028…FR-042).
 * المسار الجذري يحوّل إلى اللوحة؛ اللوحة حسب الدور والصلاحية (FR-028):
 * المحتوى يبنيه DashboardService.dashboardFor للمستخدم الحالي — كل دور
 * يرى عدّادات وقوائم تخصه فعلاً. كل الأدوار الثمانية تملك REPORTDASHBOARDVIEW
 * افتراضياً (FR-028)، فلا يُحجب أي دور عن لوحته.
 */
@Controller
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('REPORTDASHBOARDVIEW')")
    public String dashboard(Model model, Principal principal) {
        model.addAttribute("dash", dashboardService.dashboardFor(principal.getName()));
        return "dashboard/index";
    }
}
