package com.oudda.controller;

import com.oudda.model.User;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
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

/**
 * إدارة المستخدمين — §3.3 (FR-008…FR-014) و§3.4 (FR-020/021/026).
 * كل مسار محكوم بصلاحيته على مستوى الخادم (NFR-011/UR-018):
 * العرض ACCOUNT_VIEW، الإنشاء ACCOUNT_CREATE، التعديل ACCOUNT_UPDATE،
 * التفعيل/التعطيل ACCOUNT_ACTIVATE/ACCOUNT_DEACTIVATE، الحذف
 * ACCOUNT_DEACTIVATE (لا يوجد رمز ACCOUNT_DELETE في §2.6 — موثق في
 * AdminService)، الإسناد/الإلغاء ACCOUNTASSIGNROLE + ROLE_ASSIGN/ROLE_REVOKE،
 * إعادة التعيين ACCOUNTRESETPASSWORD. قواعد الحماية (لا حذف للنفس، ولا حذف
 * لآخر مدير نظام) في AdminService مع رسائل عربية واضحة.
 */
@Controller
@RequestMapping("/admin/users")
public class AdminUserController {

    private final RoleRepository roles;
    private final AdminService admin;

    public AdminUserController(RoleRepository roles, AdminService admin) {
        this.roles = roles;
        this.admin = admin;
    }

    /** نموذج إنشاء مستخدم (FR-008). */
    @Getter
    @Setter
    public static class UserCreateForm {
        @NotBlank(message = "اسم المستخدم مطلوب")
        public String name;
        @NotBlank(message = "البريد الإلكتروني مطلوب")
        @Email(message = "البريد الإلكتروني غير صحيح")
        public String email;
        public String phone;
        @NotBlank(message = "كلمة المرور مطلوبة")
        @Size(min = 8, message = "كلمة المرور قصيرة — 8 أحرف على الأقل")
        public String password;
        public User.AccountStatus accountStatus = User.AccountStatus.ACTIVE;
    }

    /** نموذج تعديل مستخدم (FR-009) — بلا كلمة مرور (لها مسارها الخاص). */
    @Getter
    @Setter
    public static class UserUpdateForm {
        @NotBlank(message = "اسم المستخدم مطلوب")
        public String name;
        @NotBlank(message = "البريد الإلكتروني مطلوب")
        @Email(message = "البريد الإلكتروني غير صحيح")
        public String email;
        public String phone;
    }

    private User actor(Principal principal) {
        return admin.loadUserByEmail(principal.getName());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ACCOUNT_VIEW')")
    public String list(Model model) {
        model.addAttribute("users", admin.listUsers());
        return "admin/users/list";
    }

    /** عرض مستخدم وأدواره وصلاحياته الفعلية (FR-026/UR-016). */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ACCOUNT_VIEW')")
    public String show(@PathVariable Long id, Model model) {
        User user = admin.loadUser(id);
        model.addAttribute("user", user);
        model.addAttribute("allRoles", roles.findAll(Sort.by("name")));
        model.addAttribute("userPermissions", user.permissionNames().stream().sorted().toList());
        return "admin/users/show";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('ACCOUNT_CREATE')")
    public String newForm(Model model) {
        model.addAttribute("form", new UserCreateForm());
        model.addAttribute("statuses", User.AccountStatus.values());
        return "admin/users/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ACCOUNT_CREATE')")
    public String create(@Valid @ModelAttribute("form") UserCreateForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("statuses", User.AccountStatus.values());
            return "admin/users/form";
        }
        try {
            User saved = admin.createUser(form.name, form.email, form.phone,
                    form.password, form.accountStatus, actor(principal));
            redirect.addFlashAttribute("notice", "تم إنشاء حساب المستخدم بنجاح");
            return "redirect:/admin/users/" + saved.getId();
        } catch (IllegalArgumentException e) {
            binding.rejectValue("email", "duplicate", e.getMessage());
            model.addAttribute("statuses", User.AccountStatus.values());
            return "admin/users/form";
        }
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasAuthority('ACCOUNT_UPDATE')")
    public String editForm(@PathVariable Long id, Model model) {
        User user = admin.loadUser(id);
        UserUpdateForm form = new UserUpdateForm();
        form.name = user.getName();
        form.email = user.getEmail();
        form.phone = user.getPhone();
        model.addAttribute("user", user);
        model.addAttribute("form", form);
        return "admin/users/edit";
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasAuthority('ACCOUNT_UPDATE')")
    public String update(@PathVariable Long id,
                         @Valid @ModelAttribute("form") UserUpdateForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("user", admin.loadUser(id));
            return "admin/users/edit";
        }
        try {
            admin.updateUser(id, form.name, form.email, form.phone, actor(principal));
            redirect.addFlashAttribute("notice", "تم تعديل بيانات المستخدم بنجاح");
            return "redirect:/admin/users/" + id;
        } catch (IllegalArgumentException e) {
            binding.rejectValue("email", "duplicate", e.getMessage());
            model.addAttribute("user", admin.loadUser(id));
            return "admin/users/edit";
        }
    }

    /** تفعيل/تعطيل/إيقاف حساب (FR-010). */
    @PostMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('ACCOUNT_ACTIVATE', 'ACCOUNT_DEACTIVATE')")
    public String setStatus(@PathVariable Long id,
                            @RequestParam User.AccountStatus status,
                            Principal principal, RedirectAttributes redirect) {
        try {
            admin.setUserStatus(id, status, actor(principal));
            redirect.addFlashAttribute("notice", "تم تغيير حالة الحساب بنجاح");
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    /** حذف مستخدم (حذف منطقي — FR-012) مع قواعد الحماية. */
    @PostMapping("/{id}/delete")
    @PreAuthorize("hasAuthority('ACCOUNT_DEACTIVATE')")
    public String delete(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            admin.deleteUser(id, actor(principal));
            redirect.addFlashAttribute("notice", "تم حذف حساب المستخدم (حذف منطقي — سجلاته محفوظة)");
            return "redirect:/admin/users";
        } catch (IllegalStateException | IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/users/" + id;
        }
    }

    /** إسناد دور لمستخدم (FR-020). */
    @PostMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('ACCOUNTASSIGNROLE') and hasAuthority('ROLE_ASSIGN')")
    public String assignRole(@PathVariable Long id, @RequestParam Long roleId,
                             Principal principal, RedirectAttributes redirect) {
        try {
            admin.assignRole(id, roleId, actor(principal));
            redirect.addFlashAttribute("notice", "تم إسناد الدور بنجاح");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    /** إلغاء دور مسند (FR-021) — تُحدَّث الصلاحيات الفعلية فوراً. */
    @PostMapping("/{id}/roles/{roleId}/revoke")
    @PreAuthorize("hasAuthority('ACCOUNTASSIGNROLE') and hasAuthority('ROLE_REVOKE')")
    public String revokeRole(@PathVariable Long id, @PathVariable Long roleId,
                             Principal principal, RedirectAttributes redirect) {
        try {
            admin.revokeRole(id, roleId, actor(principal));
            redirect.addFlashAttribute("notice", "تم إلغاء الدور بنجاح");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    /**
     * إعادة تعيين كلمة سر من المدير (ACCOUNTRESETPASSWORD — §2.6.1).
     * الكلمة المؤقتة تُعرض مرة واحدة فقط في رسالة لمرة واحدة (flash) —
     * لا تُحفظ ولا تُسجَّل، ولا يُجبر المستخدم على تغييرها (لا قيد في SRS).
     */
    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('ACCOUNTRESETPASSWORD')")
    public String resetPassword(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        String temporary = admin.resetPassword(id, actor(principal));
        redirect.addFlashAttribute("tempPassword", temporary);
        redirect.addFlashAttribute("notice",
                "تمت إعادة تعيين كلمة السر — الكلمة المؤقتة أدناه تظهر مرة واحدة فقط، أبلغها للمستخدم فوراً");
        return "redirect:/admin/users/" + id;
    }
}
