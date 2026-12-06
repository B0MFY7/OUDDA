package com.oudda.repository;

import com.oudda.model.Role;
import com.oudda.model.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    Optional<User> findByUsername(String username);
    boolean existsByEmail(String email);

    /** البحث العام (FR-218): الاسم أو اسم المستخدم أو البريد — للمخولين فقط (ACCOUNT_VIEW). */
    Page<User> findByNameContainingIgnoreCaseOrUsernameContainingIgnoreCaseOrEmailContainingIgnoreCase(
            String name, String username, String email, Pageable pageable);

    /** عدد المستخدمين (غير المحذوفين) المسند إليهم دور معين — لقواعد حماية الحذف. */
    long countByRolesContaining(Role role);

    List<User> findByRolesContaining(Role role);
}
