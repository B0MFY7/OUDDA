package com.oudda.repository;

import com.oudda.model.MaintenanceRecord;
import com.oudda.model.MaintenanceRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MaintenanceRecordRepository extends JpaRepository<MaintenanceRecord, Long> {

    /** سجلات إصلاح طلب صيانة مرتبة بالأقدم — سجل الصيانة الكامل للأصل (FR-153). */
    List<MaintenanceRecord> findByMaintenanceRequestOrderByCreatedAtAsc(MaintenanceRequest request);

    /** سجل الإصلاح الجاري لطلب (يُنشأ عند البدء ويُستكمل عند الإكمال — FR-147/148). */
    Optional<MaintenanceRecord> findFirstByMaintenanceRequestOrderByCreatedAtDesc(MaintenanceRequest request);
}
