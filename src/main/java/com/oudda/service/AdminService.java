package com.oudda.service;

import com.oudda.model.Permission;
import com.oudda.model.Role;
import com.oudda.model.User;
import com.oudda.repository.PermissionRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Set;

/**
 * إدارة المستخدمين والأدوار والصلاحيات — §3.3 (FR-008…FR-014) و§3.4 (FR-015…FR-027).
 *
 * <p>قواعد الحماية المطبقة هنا (كل رفض برسالة عربية واضحة):
 * <ul>
 *   <li>لا حذف لدور مُسند لأي مستخدم (الدفعة 1 — بند 4).</li>
 *   <li>لا حذف للمستخدم لنفسه، ولا تعطيل/إيقاف لنفسه (قاعدة سلامة تشغيلية:
 *       تمنع قفل الحساب الوحيد القادر على الإدارة؛ ليست قيداً من SRS).</li>
 *   <li>لا حذف ولا تعطيل ولا إلغاء دور لآخر مدير نظام (super admin).</li>
 *   <li>إسناد دور مدير النظام مقصور على مدير نظام قائم (§2.11: منح صلاحيات
 *       مرتفعة عملية حساسة؛ ROLE-01: حسابات الإدارة العليا لمدير النظام).</li>
 *   <li>تعارض الأدوار FR-027/§2.10: المراجع لا يجمع مع أي دور تشغيلي يعدّل
 *       ما يراجعه (مدير المؤسسة، مدير الأصول، أمين المستودع، مسؤول الاعتماد،
 *       فني الصيانة) — لأن §2.10 يمنع المراجع من تعديل ما يراجعه ومن تنفيذ
 *       تسليم/استلام ومن اعتماد الطلبات. الموظف/المستعير لا يتعارض مع المراجع
 *       (دور المستعير ليس دوراً إدارياً تشغيلياً).</li>
 * </ul>
 *
 * <p>ملاحظتان عن رموز الصلاحيات (§2.6):
 * <ul>
 *   <li>لا يوجد رمز ACCOUNT_DELETE ولا ROLE_DELETE في §2.6 — فحذف المستخدم
 *       محكوم بصلاحية ACCOUNT_DEACTIVATE (أقرب رمز لإنهاء الحساب)، وحذف الدور
 *       محكوم بصلاحية ROLE_UPDATE (أقرب رمز لإدارة الأدوار). يُضبط ذلك في
 *       المتحكمات بـ@PreAuthorize، لا هنا.</li>
 *   <li>إسناد/إلغاء دور للمستخدم يتطلب معاً ACCOUNTASSIGNROLE وROLE_ASSIGN /
 *       ROLE_REVOKE — الرمزان يصفان الفعل نفسه من جهتين (§2.6.1 و§2.6.2).</li>
 * </ul>
 *
 * <p>كلمة المرور المؤقتة: تُولَّد عشوائياً (SecureRandom) وتُشفَّر بـBCrypt
 * (NFR-009) وتُعاد قيمتها مرة واحدة للمتصل ليعرضها للمدير — ولا تُحفظ ولا
 * تُسجَّل في أي سجل تدقيق. لا يوجد في SRS قيد «إجبار على التغيير عند أول
 * دخول» (FR-006 تغيير اختياري للمستخدم، FR-007 استعادة آمنة)، فلم يُضف
 * أي عمود must_change_password ولا أي قيد إجبار — والمستخدم يغيّرها متى
 * شاء من صفحة تغيير كلمة المرور (FR-006).
 */
@Service
@Transactional
public class AdminService {

    public static final String ADMIN_ROLE_NAME = "مدير النظام";
    public static final String AUDITOR_ROLE_NAME = "المراجع";

    /** أدوار تشغيلية تتعارض مع المراجع (§2.10). */
    public static final Set<String> AUDITOR_CONFLICT_ROLES = Set.of(
            "مدير المؤسسة", "مدير الأصول", "أمين المستودع", "مسؤول الاعتماد", "فني الصيانة");

    /**
     * الحد الأدنى التقني لطول كلمة المرور — أرضية تنفيذية فقط (8 أحرف).
     * سياسة كلمات المرور الكاملة (الطول، التعقيد، الانتهاء، المحاولات)
     * من بنود §4.16 غير المعتمدة (د-12) ولم تُعتمد بعد، فلا يُدَّعى هنا
     * أنها سياسة معتمدة.
     */
    public static final int MIN_PASSWORD_LENGTH = 8;

    private static final String TEMP_PASSWORD_ALPHABET =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;

    public AdminService(UserRepository users, RoleRepository roles,
                        PermissionRepository permissions, PasswordEncoder passwordEncoder,
                        AuditService audit) {
        this.users = users;
        this.roles = roles;
        this.permissions = permissions;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
    }

    /** كلمة مرور مؤقتة عشوائية (بلا أحرف ملتبسة: لا O/0 ولا I/l/1). */
    public static String generateTemporaryPassword(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(TEMP_PASSWORD_ALPHABET.charAt(RANDOM.nextInt(TEMP_PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }

    // ---------- المستخدمون (FR-008…FR-014) ----------

    /** كل المستخدمين مع أدوارهم مهيأة — للقائمة (FR-017/FR-011). */
    public java.util.List<User> listUsers() {
        java.util.List<User> all = users.findAll(
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        all.forEach(this::initializeRoles);
        return all;
    }

    /** كل الأدوار مع صلاحياتها مهيأة — للقائمة (FR-017). */
    public java.util.List<Role> listRoles() {
        java.util.List<Role> all = roles.findAll(
                org.springframework.data.domain.Sort.by("name"));
        all.forEach(r -> r.getPermissions().size());
        return all;
    }

    public User createUser(String name, String email, String phone, String rawPassword,
                           User.AccountStatus status, User actor) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("اسم المستخدم مطلوب");
        }
        if (email == null || email.isBlank() || !email.contains("@")) {
            throw new IllegalArgumentException("البريد الإلكتروني غير صحيح");
        }
        if (users.existsByEmail(email.trim())) {
            throw new IllegalArgumentException("البريد الإلكتروني مستخدم من قبل");
        }
        requirePasswordLength(rawPassword);
        User user = new User();
        user.setName(name.trim());
        user.setEmail(email.trim());
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setAccountStatus(status == null ? User.AccountStatus.ACTIVE : status);
        User saved = users.save(user);
        audit.log(actor, "USER_CREATE", "User", saved.getId(),
                "إنشاء حساب المستخدم " + saved.getName() + " (" + saved.getEmail() + ")");
        return saved;
    }

    public User updateUser(Long userId, String name, String email, String phone, User actor) {
        User user = loadUser(userId);
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("اسم المستخدم مطلوب");
        }
        if (email == null || email.isBlank() || !email.contains("@")) {
            throw new IllegalArgumentException("البريد الإلكتروني غير صحيح");
        }
        String cleanEmail = email.trim();
        if (!cleanEmail.equals(user.getEmail()) && users.existsByEmail(cleanEmail)) {
            throw new IllegalArgumentException("البريد الإلكتروني مستخدم من قبل");
        }
        user.setName(name.trim());
        user.setEmail(cleanEmail);
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        User saved = users.save(user);
        audit.log(actor, "USER_UPDATE", "User", saved.getId(),
                "تعديل بيانات المستخدم " + saved.getName() + " (" + saved.getEmail() + ")");
        return saved;
    }

    /** تفعيل/تعطيل/إيقاف حساب (FR-010) — مع منع تعطيل النفس وآخر مدير نظام. */
    public User setUserStatus(Long userId, User.AccountStatus status, User actor) {
        User user = loadUser(userId);
        if (status != User.AccountStatus.ACTIVE) {
            if (actor != null && user.getId().equals(actor.getId())) {
                throw new IllegalStateException("لا يمكنك تعطيل حسابك أنت أو إيقافه — عطّل حساباً آخر");
            }
            if (isLastAdmin(user)) {
                throw new IllegalStateException("لا يمكن تعطيل آخر مدير نظام — عيّن مدير نظام آخر أولاً");
            }
        }
        User.AccountStatus old = user.getAccountStatus();
        user.setAccountStatus(status);
        User saved = users.save(user);
        audit.log(actor, "USER_STATUS_CHANGE", "User", saved.getId(),
                "تغيير حالة الحساب " + saved.getEmail() + " من " + old + " إلى " + status);
        return saved;
    }

    /**
     * حذف مستخدم (حذف منطقي DR-039 — تُحفظ سجلاته وطلباته، FR-012/UR-014).
     * القواعد: لا حذف للنفس، ولا حذف لآخر مدير نظام.
     */
    public void deleteUser(Long userId, User actor) {
        User user = loadUser(userId);
        if (actor != null && user.getId().equals(actor.getId())) {
            throw new IllegalStateException("لا يمكنك حذف حسابك أنت");
        }
        if (isLastAdmin(user)) {
            throw new IllegalStateException("لا يمكن حذف آخر مدير نظام — عيّن مدير نظام آخر أولاً");
        }
        users.delete(user);
        audit.log(actor, "USER_DELETE", "User", user.getId(),
                "حذف حساب المستخدم " + user.getName() + " (" + user.getEmail() + ") — حذف منطقي");
    }

    /**
     * إعادة تعيين كلمة سر من المدير (ACCOUNTRESETPASSWORD — §2.6.1).
     * تُعاد كلمة مؤقتة عشوائية مرة واحدة للمتصل (المتحكم يعرضها للمدير
     * في رسالة لمرة واحدة)؛ ولا تُحفظ ولا تُسجَّل قيمتها في أي مكان.
     */
    public String resetPassword(Long userId, User actor) {
        User user = loadUser(userId);
        String temporary = generateTemporaryPassword(12);
        user.setPassword(passwordEncoder.encode(temporary));
        users.save(user);
        audit.log(actor, "PASSWORD_RESET", "User", user.getId(),
                "إعادة تعيين كلمة سر المستخدم " + user.getEmail() + " بكلمة مؤقتة");
        return temporary;
    }

    /** تغيير المستخدم كلمة سره بنفسه (FR-006) — بعد التحقق من الحالية. */
    public void changeOwnPassword(Long userId, String currentRaw, String newRaw, String confirmRaw) {
        User user = loadUser(userId);
        if (currentRaw == null || !passwordEncoder.matches(currentRaw, user.getPassword())) {
            throw new IllegalArgumentException("كلمة المرور الحالية غير صحيحة");
        }
        requirePasswordLength(newRaw);
        if (!newRaw.equals(confirmRaw)) {
            throw new IllegalArgumentException("كلمة المرور الجديدة وتأكيدها غير متطابقتين");
        }
        if (passwordEncoder.matches(newRaw, user.getPassword())) {
            throw new IllegalArgumentException("كلمة المرور الجديدة مطابقة للحالية — اختر كلمة مختلفة");
        }
        user.setPassword(passwordEncoder.encode(newRaw));
        users.save(user);
        audit.log(user, "PASSWORD_CHANGE", "User", user.getId(), "تغيير كلمة السر الخاصة");
    }

    // ---------- الأدوار والصلاحيات (FR-015…FR-027) ----------

    /** إسناد دور لمستخدم (FR-020) — مع فحص التعارض (FR-027) وحماية دور المدير. */
    public void assignRole(Long userId, Long roleId, User actor) {
        User user = loadUser(userId);
        Role role = loadRole(roleId);
        if (user.getRoles().contains(role)) {
            throw new IllegalArgumentException("الدور «" + role.getName() + "» مسند للمستخدم أصلاً");
        }
        if (ADMIN_ROLE_NAME.equals(role.getName()) && !hasRole(actor, ADMIN_ROLE_NAME)) {
            throw new IllegalStateException("إسناد دور مدير النظام مقصور على مدير نظام قائم");
        }
        requireNoConflict(user, role);
        user.getRoles().add(role);
        users.save(user);
        audit.log(actor, "ROLE_ASSIGN", "User", user.getId(),
                "إسناد دور «" + role.getName() + "» إلى المستخدم " + user.getEmail());
    }

    /** إلغاء دور مسند (FR-021) — مع منع إلغاء دور آخر مدير نظام. */
    public void revokeRole(Long userId, Long roleId, User actor) {
        User user = loadUser(userId);
        Role role = loadRole(roleId);
        if (!user.getRoles().contains(role)) {
            throw new IllegalArgumentException("الدور «" + role.getName() + "» غير مسند لهذا المستخدم");
        }
        if (ADMIN_ROLE_NAME.equals(role.getName()) && isLastAdmin(user)) {
            throw new IllegalStateException("لا يمكن إلغاء دور مدير النظام عن آخر مدير نظام");
        }
        user.getRoles().remove(role);
        users.save(user);
        audit.log(actor, "ROLE_REVOKE", "User", user.getId(),
                "إلغاء دور «" + role.getName() + "» عن المستخدم " + user.getEmail());
    }

    public Role createRole(String name, String description, User actor) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("اسم الدور مطلوب");
        }
        String cleanName = name.trim();
        if (roles.findByName(cleanName).isPresent()) {
            throw new IllegalArgumentException("يوجد دور بهذا الاسم أصلاً");
        }
        Role role = new Role(cleanName);
        role.setDescription(description == null || description.isBlank() ? null : description.trim());
        Role saved = roles.save(role);
        audit.log(actor, "ROLE_CREATE", "Role", saved.getId(), "إنشاء الدور «" + saved.getName() + "»");
        return saved;
    }

    public Role updateRole(Long roleId, String name, String description, User actor) {
        Role role = loadRole(roleId);
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("اسم الدور مطلوب");
        }
        String cleanName = name.trim();
        if (com.oudda.config.PermissionCatalog.ROLES.contains(role.getName())
                && !cleanName.equals(role.getName())) {
            // قواعد الحماية (آخر مدير، تعارض المراجع، منع حذف المزروع) كلها
            // مبنية على أسماء الأدوار الثمانية — فتغيير الاسم يكسرها صامتاً.
            throw new IllegalStateException("لا يمكن تغيير اسم دور من أدوار النظام الثمانية — عدّل وصفه فقط");
        }
        if (!cleanName.equals(role.getName()) && roles.findByName(cleanName).isPresent()) {
            throw new IllegalArgumentException("يوجد دور بهذا الاسم أصلاً");
        }
        role.setName(cleanName);
        role.setDescription(description == null || description.isBlank() ? null : description.trim());
        Role saved = roles.save(role);
        audit.log(actor, "ROLE_UPDATE", "Role", saved.getId(), "تعديل الدور «" + saved.getName() + "»");
        return saved;
    }

    /**
     * حذف دور — القاعدتان: لا حذف لدور مُسند لأي مستخدم، ولا حذف لدور من
     * الأدوار الثمانية المزروعة (أدوار نظام — تُعدَّل صلاحياتها فقط).
     * سبب القاعدة الثانية تقني موثق: الحذف منطقي (DR-039) والاسم فريد،
     * فحذف دور مزروع ثم إعادة الإقلاع يجعل البذرة تعيد إدخال الاسم نفسه
     * فينفجر قيد التفرد — فالحذف مقصور على الأدوار المخصصة المنشأة من الواجهة.
     */
    public void deleteRole(Long roleId, User actor) {
        Role role = loadRole(roleId);
        long assignedUsers = users.countByRolesContaining(role);
        if (assignedUsers > 0) {
            throw new IllegalStateException("لا يمكن حذف دور «" + role.getName()
                    + "» لأنه مسند إلى " + assignedUsers + " مستخدم — ألغِ إسناده أولاً");
        }
        if (com.oudda.config.PermissionCatalog.ROLES.contains(role.getName())) {
            throw new IllegalStateException("لا يمكن حذف دور «" + role.getName()
                    + "» لأنه من أدوار النظام الثمانية — عدّل صلاحياته بدل حذفه");
        }
        roles.delete(role);
        audit.log(actor, "ROLE_DELETE", "Role", role.getId(), "حذف الدور «" + role.getName() + "»");
    }

    /** ربط مجموعة صلاحيات بدور (FR-019) — مزامنة كاملة مع المجموعة المختارة. */
    public void syncRolePermissions(Long roleId, Set<String> permissionNames, User actor) {
        Role role = loadRole(roleId);
        Set<Permission> wanted = new java.util.HashSet<>();
        for (String name : permissionNames) {
            wanted.add(permissions.findByName(name)
                    .orElseThrow(() -> new IllegalArgumentException("صلاحية غير معروفة: " + name)));
        }
        role.getPermissions().clear();
        role.getPermissions().addAll(wanted);
        roles.save(role);
        audit.log(actor, "PERMISSION_ASSIGN", "Role", role.getId(),
                "تحديث صلاحيات الدور «" + role.getName() + "» إلى " + wanted.size() + " صلاحية");
    }

    // ---------- أدوات ----------

    /** هل المستخدم هو آخر حامل لدور مدير النظام؟ */
    public boolean isLastAdmin(User user) {
        if (user == null || !hasRole(user, ADMIN_ROLE_NAME)) {
            return false;
        }
        Role admin = roles.findByName(ADMIN_ROLE_NAME).orElseThrow();
        return users.countByRolesContaining(admin) <= 1;
    }

    public boolean hasRole(User user, String roleName) {
        if (user == null) {
            return false;
        }
        return user.getRoles().stream().anyMatch(r -> roleName.equals(r.getName()));
    }

    public User loadUser(Long userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        initializeRoles(user);
        return user;
    }

    public Role loadRole(Long roleId) {
        Role role = roles.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("الدور غير موجود"));
        role.getPermissions().size();
        return role;
    }

    public User loadUserByEmail(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        initializeRoles(user);
        return user;
    }

    /**
     * تهيئة أدوار المستخدم وصلاحياتها داخل المعاملة — لأن المتحكمات والقوالب
     * تقرأ permissionNames() بعد انتهاء المعاملة (كيانات منفصلة).
     */
    private void initializeRoles(User user) {
        user.getRoles().size();
        for (Role role : user.getRoles()) {
            role.getPermissions().size();
        }
    }

    private void requireNoConflict(User user, Role newRole) {
        boolean userIsAuditor = hasRole(user, AUDITOR_ROLE_NAME);
        boolean newIsAuditor = AUDITOR_ROLE_NAME.equals(newRole.getName());
        boolean userHasOperational = user.getRoles().stream()
                .anyMatch(r -> AUDITOR_CONFLICT_ROLES.contains(r.getName()));
        boolean newIsOperational = AUDITOR_CONFLICT_ROLES.contains(newRole.getName());
        if ((userIsAuditor && newIsOperational) || (newIsAuditor && userHasOperational)) {
            throw new IllegalStateException("تعارض أدوار (§2.10): المراجع لا يجمع مع دور تشغيلي "
                    + "يعدّل ما يراجعه — ألغِ أحد الدورين أولاً");
        }
    }

    private void requirePasswordLength(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "كلمة المرور قصيرة — 8 أحرف على الأقل (أرضية تنفيذية؛ سياسة كلمات المرور غير معتمدة بعد — د-12)");
        }
    }
}
