package com.oudda.controller;

import com.oudda.model.User;
import com.oudda.repository.UserRepository;
import com.oudda.service.NotificationService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * مركز الإشعارات — §3.15 (FR-169…FR-181)، الدفعة 5: قائمة إشعارات
 * المستخدم، تعليم كمقروء، تعليم الكل، تفضيلات المستخدم لكل نوع،
 * وإدارة الأنواع عموماً (للمدير — NOTIFICATION_MANAGE).
 * الضغطة على إشعار تفتح صفحته المرتبطة (طلب/بلاغ) من رابطه — لا
 * إشعارات بلا مرجع عامل.
 */
@Controller
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationService notifications;
    private final UserRepository users;

    public NotificationController(NotificationService notifications, UserRepository users) {
        this.notifications = notifications;
        this.users = users;
    }

    private User actor(Principal principal) {
        return users.findByEmail(principal.getName())
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('NOTIFICATION_VIEW')")
    public String list(Model model, Principal principal) {
        User user = actor(principal);
        model.addAttribute("notifications", notifications.listFor(user));
        model.addAttribute("unread", notifications.unreadCount(user));
        Map<String, Boolean> preferences = new LinkedHashMap<>();
        for (String type : NotificationService.TYPES) {
            preferences.put(type, !notifications.userMuted(user, type));
        }
        model.addAttribute("preferences", preferences);
        model.addAttribute("typeLabels", NotificationService.TYPE_LABELS);
        Map<String, Boolean> typeStatus = new LinkedHashMap<>();
        for (String type : NotificationService.TYPES) {
            typeStatus.put(type, notifications.typeEnabled(type));
        }
        model.addAttribute("typeStatus", typeStatus);
        return "notifications/list";
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("hasAuthority('NOTIFICATIONMARKREAD')")
    public String markRead(@PathVariable Long id, Principal principal) {
        notifications.markRead(actor(principal), id);
        return "redirect:/notifications";
    }

    @PostMapping("/read-all")
    @PreAuthorize("hasAuthority('NOTIFICATIONMARKREAD')")
    public String markAllRead(Principal principal, Model model) {
        int count = notifications.markAllRead(actor(principal));
        model.addAttribute("notice", "عُلّم " + count + " إشعاراً كمقروء");
        return list(model, principal);
    }

    @PostMapping("/preferences")
    @PreAuthorize("hasAuthority('NOTIFICATION_VIEW')")
    public String setPreference(@RequestParam String type,
                                @RequestParam(defaultValue = "false") boolean enabled,
                                Principal principal, Model model) {
        try {
            notifications.setUserPreference(actor(principal), type, enabled);
            model.addAttribute("notice", "حُفظ تفضيل الإشعار");
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return list(model, principal);
    }

    @PostMapping("/types")
    @PreAuthorize("hasAuthority('NOTIFICATION_MANAGE')")
    public String setType(@RequestParam String type,
                          @RequestParam(defaultValue = "false") boolean enabled,
                          Principal principal, Model model) {
        try {
            notifications.setTypeEnabled(type, enabled);
            model.addAttribute("notice", "حُفظ إعداد نوع الإشعار");
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return list(model, principal);
    }
}
