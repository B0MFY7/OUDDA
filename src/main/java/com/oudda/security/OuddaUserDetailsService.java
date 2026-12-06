package com.oudda.security;

import com.oudda.model.User;
import com.oudda.repository.UserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.stream.Collectors;

/**
 * تحميل المستخدم للمصادقة: البريد الإلكتروني هو معرّف الدخول،
 * والسلطات (authorities) هي رموز الصلاحيات الـ81 عبر الأدوار —
 * فصل المصادقة عن التفويض (§2.2)، والتحقق على مستوى الخادم (NFR-011).
 * الحسابات غير النشطة/الموقوفة/المقفلة مرفوضة قبل كلمة المرور (§2.8).
 */
@Service
public class OuddaUserDetailsService implements UserDetailsService {

    private final UserRepository users;

    public OuddaUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("بيانات الدخول غير صحيحة"));
        boolean enabled = user.getAccountStatus() == User.AccountStatus.ACTIVE;
        return org.springframework.security.core.userdetails.User.builder()
                .username(user.getEmail())
                .password(user.getPassword())
                .authorities(user.permissionNames().stream()
                        .map(SimpleGrantedAuthority::new)
                        .collect(Collectors.toSet()))
                .accountExpired(false)
                .accountLocked(!enabled)
                .credentialsExpired(false)
                .disabled(!enabled)
                .build();
    }
}
