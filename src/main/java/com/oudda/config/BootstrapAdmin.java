package com.oudda.config;

import com.oudda.model.Role;
import com.oudda.model.User;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import com.oudda.service.AdminService;
import com.oudda.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * إنشاء أول مدير نظام عند أول إقلاع — «تسجيل أول مدير» (الدفعة 1، PLAN.md §5).
 * يعمل فقط عندما يكون جدول المستخدمين فارغاً تماماً؛ بعدها لا يفعل شيئاً أبداً.
 *
 * <p>البريد من متغير البيئة OUDDA_ADMIN_EMAIL (الافتراضي admin@oudda.local) —
 * وكلمة المرور مؤقتة عشوائية (16 حرفاً) تُطبع مرة واحدة في سجل الخادم فقط
 * (مثل كلمة المرور المولّدة في Spring Boot نفسه) ولا تُحفظ ولا تُكتب في أي
 * ملف. على المدير تغييرها فوراً من صفحة تغيير كلمة المرور (FR-006).
 * لا يوجد في SRS إجبار على التغيير عند أول دخول، فلم يُضف أي قيد إجبار.
 */
@Component
@Order(2)
public class BootstrapAdmin implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;

    public BootstrapAdmin(UserRepository users, RoleRepository roles,
                          PasswordEncoder passwordEncoder, AuditService audit) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (users.count() > 0) {
            return;
        }
        Role adminRole = roles.findByName(AdminService.ADMIN_ROLE_NAME).orElseThrow();
        String email = System.getenv().getOrDefault("OUDDA_ADMIN_EMAIL", "admin@oudda.local");
        if (users.findByEmail(email).isPresent()) {
            return;
        }
        String temporaryPassword = AdminService.generateTemporaryPassword(16);
        User admin = new User();
        admin.setName("مدير النظام");
        admin.setEmail(email);
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode(temporaryPassword));
        admin.setAccountStatus(User.AccountStatus.ACTIVE);
        admin.getRoles().add(adminRole);
        users.save(admin);
        audit.log(null, "BOOTSTRAP_ADMIN", "User", admin.getId(),
                "إنشاء أول مدير نظام عند أول إقلاع (" + email + ")");
        log.warn("أُنشئ أول مدير نظام — البريد: {} — كلمة المرور المؤقتة (تظهر مرة واحدة هنا فقط، غيّرها فوراً من صفحة تغيير كلمة المرور): {}",
                email, temporaryPassword);
    }
}
