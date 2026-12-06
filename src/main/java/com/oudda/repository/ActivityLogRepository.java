package com.oudda.repository;

import com.oudda.model.ActivityLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {
    List<ActivityLog> findTop10ByOrderByCreatedAtDesc();

    /** البحث العام (FR-220): الإجراء أو الوصف أو نوع الكيان — للمخولين فقط (AUDITLOGVIEW). */
    Page<ActivityLog> findByActionContainingIgnoreCaseOrDescriptionContainingIgnoreCaseOrEntityTypeContainingIgnoreCase(
            String action, String description, String entityType, Pageable pageable);

    /** سجلات النظام والأمن (الدفعة 5/6): الأحدث أولاً بترقيم. */
    Page<ActivityLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /** الأحداث الأمنية فقط (LOGIN_FAILED وما شابه) — لصفحة سجلات النظام. */
    Page<ActivityLog> findByActionStartingWithOrderByCreatedAtDesc(String prefix, Pageable pageable);
}
