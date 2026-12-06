package com.oudda.controller;

import com.oudda.service.AdminService;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

/**
 * تغيير المستخدم كلمة سره بنفسه — FR-006 (بعد التحقق من هويته/كلمة سره الحالية).
 * لا يوجد في SRS إجبار على التغيير عند أول دخول، فلا يُفرض هنا أي قيد إجبار —
 * الصفحة متاحة لكل مصدّق لتغيير كلمته متى شاء، وهي الوجهة التي يُحال إليها
 * مدير النظام بعد إنشاء حسابه بكلمة مؤقتة.
 */
@Controller
@RequestMapping("/account/password")
public class AccountController {

    private final AdminService admin;

    public AccountController(AdminService admin) {
        this.admin = admin;
    }

    @Getter
    @Setter
    public static class PasswordChangeForm {
        @NotBlank(message = "كلمة المرور الحالية مطلوبة")
        public String currentPassword;
        @NotBlank(message = "كلمة المرور الجديدة مطلوبة")
        @Size(min = 8, message = "كلمة المرور قصيرة — 8 أحرف على الأقل")
        public String newPassword;
        @NotBlank(message = "تأكيد كلمة المرور مطلوب")
        public String confirmPassword;
    }

    @GetMapping
    public String form(Model model) {
        model.addAttribute("form", new PasswordChangeForm());
        return "account/password";
    }

    @PostMapping
    public String change(@Valid @ModelAttribute("form") PasswordChangeForm form,
                         BindingResult binding, Principal principal,
                         RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return "account/password";
        }
        try {
            var user = admin.loadUserByEmail(principal.getName());
            admin.changeOwnPassword(user.getId(), form.currentPassword,
                    form.newPassword, form.confirmPassword);
            redirect.addFlashAttribute("notice", "تم تغيير كلمة المرور بنجاح");
            return "redirect:/dashboard";
        } catch (IllegalArgumentException e) {
            binding.rejectValue("currentPassword", "invalid", e.getMessage());
            return "account/password";
        }
    }
}
