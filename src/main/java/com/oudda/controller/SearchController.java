package com.oudda.controller;

import com.oudda.model.User;
import com.oudda.service.SearchService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;

/**
 * البحث العام — §3.19 (FR-216…FR-221)، الدفعة 3.
 * صفحة واحدة GET /search — أي مستخدم مصدّق؛ المجموعات نفسها
 * تُصفّى حسب صلاحيات الباحث داخل SearchService (FR-221).
 */
@Controller
public class SearchController {

    private final SearchService searchService;

    public SearchController(SearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping("/search")
    @PreAuthorize("isAuthenticated()")
    public String search(@RequestParam(defaultValue = "") String q,
                         Model model, Principal principal) {
        User actor = searchService.loadUser(principal.getName());
        SearchService.SearchResults results = searchService.search(actor, q);
        model.addAttribute("q", q == null ? "" : q.trim());
        model.addAttribute("results", results);
        return "search/results";
    }
}
