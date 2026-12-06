package com.oudda.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * المستخدم — DR-001 (§2.8: حالات الحساب).
 * دور واحد أو أكثر عبر role_user (DR-017) — لا عمود role_id أحادي هنا؛
 * عمود role_id القديم في قاعدة Supabase يُترك غير مربوط (فرق موثق في REPORT.md).
 * الحذف المنطقي (DR-039): تعطيل الحساب يمنع عمليات جديدة دون حذف طلباته وسجلاته (§2.8).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "users")
@SQLDelete(sql = "UPDATE users SET deleted_at = now(), version = version + 1 WHERE id = ? AND version = ?")
@SQLRestriction("deleted_at IS NULL")
public class User extends BaseEntity {

    /** حالات الحساب (§2.8): نشط، غير نشط، موقوف مؤقتاً، مقفل، بانتظار التفعيل. */
    public enum AccountStatus {
        ACTIVE, INACTIVE, SUSPENDED, LOCKED, PENDING_ACTIVATION
    }

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    /** اسم المستخدم «إن كان معتمداً» (DR-001) — اختياري. */
    @Column(name = "username", unique = true, length = 100)
    private String username;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "phone", length = 30)
    private String phone;

    /** كلمة المرور مشفرة بـBCrypt حصراً (NFR-009) — لا نص صريح أبداً. */
    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false, length = 30)
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    /** أدوار المستخدم — كثير-إلى-كثير عبر role_user (DR-017). */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "role_user",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<Role> roles = new HashSet<>();

    /** كل رموز الصلاحيات الممنوحة للمستخدم عبر أدواره (للتحقق على الخادم — NFR-011). */
    public Set<String> permissionNames() {
        Set<String> names = new HashSet<>();
        for (Role role : roles) {
            for (Permission p : role.getPermissions()) {
                names.add(p.getName());
            }
        }
        return names;
    }

    public boolean hasPermission(String permissionName) {
        return permissionNames().contains(permissionName);
    }
}
