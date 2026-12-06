package com.oudda.controller;

import com.oudda.config.PermissionCatalog;
import com.oudda.model.Role;
import com.oudda.model.User;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import com.oudda.service.AdminService;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.NotBlank;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * إدارة الأدوار والصلاحيات — §3.4 (FR-015…FR-019/FR-025).
 * العرض ROLE_VIEW، الإنشاء ROLE_CREATE، التعديل ROLE_UPDATE،
 * ربط الصلاحيات PERMISSION_ASSIGN + PERMISSION_REVOKE (المزامنة كاملة).
 * حذف الدور محكوم بـROLE_UPDATE — لا يوجد رمز ROLE_DELETE في §2.6
 * (موثق في AdminService) — وقاعدته: لا حذف لدور مُسند لأي مستخدم.
 */
@Controller
@RequestMapping("/admin/roles")
public class AdminRoleController {

    private final AdminService admin;
    private final UserRepository users;
    private final RoleRepository roles;

    public AdminRoleController(AdminService admin, UserRepository users,
                               RoleRepository roles) {
        this.admin = admin;
        this.users = users;
        this.roles = roles;
    }

    /** نموذج دور (FR-015/016). */
    @Getter
    @Setter
    public static class RoleForm {
        @NotBlank(message = "اسم الدور مطلوب")
        public String name;
        public String description;
    }

    private User actor(Principal principal) {
        return admin.loadUserByEmail(principal.getName());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ROLE_VIEW')")
    public String list(Model model) {
        List<Role> all = admin.listRoles();
        model.addAttribute("roles", all);
        // عدد المستخدمين المسند إليهم كل دور — لبيان قاعدة حماية الحذف.
        java.util.Map<Long, Long> assignedCounts = new java.util.HashMap<>();
        for (Role role : all) {
            assignedCounts.put(role.getId(), users.countByRolesContaining(role));
        }
        model.addAttribute("assignedCounts", assignedCounts);
        return "admin/roles/list";
    }

    /** عرض دور وصلاحياته (FR-017) + نموذج مزامنة الصلاحيات (FR-019). */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_VIEW')")
    public String show(@PathVariable Long id, Model model) {
        Role role = admin.loadRole(id);
        model.addAttribute("role", role);
        model.addAttribute("isSystemRole", PermissionCatalog.ROLES.contains(role.getName()));
        model.addAttribute("permissionGroups", PermissionCatalog.PERMISSION_GROUPS);
        model.addAttribute("assignedCount", users.countByRolesContaining(role));
        model.addAttribute("rolePermissionNames",
                role.getPermissions().stream().map(p -> p.getName()).collect(java.util.stream.Collectors.toSet()));
        return "admin/roles/show";
    }

    @GetMapping("/new")
    @PreAuthorize("hasAuthority('ROLE_CREATE')")
    public String newForm(Model model) {
        model.addAttribute("form", new RoleForm());
        return "admin/roles/form";
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_CREATE')")
    public String create(@Valid @ModelAttribute("form") RoleForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return "admin/roles/form";
        }
        try {
            Role saved = admin.createRole(form.name, form.description, actor(principal));
            redirect.addFlashAttribute("notice", "تم إنشاء الدور بنجاح — حدّد صلاحياته من صفحة الدور");
            return "redirect:/admin/roles/" + saved.getId();
        } catch (IllegalArgumentException e) {
            binding.rejectValue("name", "duplicate", e.getMessage());
            return "admin/roles/form";
        }
    }

    @GetMapping("/{id}/edit")
    @PreAuthorize("hasAuthority('ROLE_UPDATE')")
    public String editForm(@PathVariable Long id, Model model) {
        Role role = admin.loadRole(id);
        RoleForm form = new RoleForm();
        form.name = role.getName();
        form.description = role.getDescription();
        model.addAttribute("role", role);
        model.addAttribute("form", form);
        return "admin/roles/edit";
    }

    @PostMapping("/{id}")
    @PreAuthorize("hasAuthority('ROLE_UPDATE')")
    public String update(@PathVariable Long id,
                         @Valid @ModelAttribute("form") RoleForm form,
                         BindingResult binding, Model model,
                         Principal principal, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("role", admin.loadRole(id));
            return "admin/roles/edit";
        }
        try {
            admin.updateRole(id, form.name, form.description, actor(principal));
            redirect.addFlashAttribute("notice", "تم تعديل الدور بنجاح");
            return "redirect:/admin/roles/" + id;
        } catch (IllegalArgumentException e) {
            binding.rejectValue("name", "duplicate", e.getMessage());
            model.addAttribute("role", admin.loadRole(id));
            return "admin/roles/edit";
        }
    }

    /** حذف دور — القاعدة: لا حذف لدور مُسند لأي مستخدم. */
    @PostMapping("/{id}/delete")
    @PreAuthorize("hasAuthority('ROLE_UPDATE')")
    public String delete(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            admin.deleteRole(id, actor(principal));
            redirect.addFlashAttribute("notice", "تم حذف الدور بنجاح");
            return "redirect:/admin/roles";
        } catch (IllegalStateException | IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/roles/" + id;
        }
    }

    /** ربط صلاحيات بدور (FR-019) — مزامنة المجموعة المختارة كاملةً. */
    @PostMapping("/{id}/permissions")
    @PreAuthorize("hasAuthority('PERMISSION_ASSIGN') and hasAuthority('PERMISSION_REVOKE')")
    public String syncPermissions(@PathVariable Long id,
                                  @RequestParam(required = false) List<String> permissions,
                                  Principal principal, RedirectAttributes redirect) {
        try {
            admin.syncRolePermissions(id,
                    permissions == null ? Set.of() : new HashSet<>(permissions),
                    actor(principal));
            redirect.addFlashAttribute("notice", "تم تحديث صلاحيات الدور بنجاح");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/roles/" + id;
    }
}
