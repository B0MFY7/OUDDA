package com.oudda.repository;

import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface MaintenanceRequestRepository extends JpaRepository<MaintenanceRequest, Long> {
    long countByStatus(MaintenanceRequest.MaintenanceStatus status);

    /** طلبات الصيانة المسندة لفني معين وما زالت مفتوحة — للوحة الفني (FR-037). */
    List<MaintenanceRequest> findTop10ByAssignedToAndStatusInOrderByReportedAtDesc(
            User assignedTo, Collection<MaintenanceRequest.MaintenanceStatus> statuses);

    long countByAssignedToAndStatusIn(User assignedTo,
                                      Collection<MaintenanceRequest.MaintenanceStatus> statuses);

    /** عرض طلبات الصيانة حسب الصلاحية والحالة والمسؤول (FR-140). */
    List<MaintenanceRequest> findByStatusOrderByReportedAtDesc(MaintenanceRequest.MaintenanceStatus status);

    List<MaintenanceRequest> findByReportedByOrderByReportedAtDesc(User reportedBy);

    List<MaintenanceRequest> findByAssignedToOrderByReportedAtDesc(User assignedTo);

    /** بلاغات مفتوحة غير مسندة بعد — يراها الفني ليستلم منها (FR-140/141). */
    List<MaintenanceRequest> findByStatusAndAssignedToIsNullOrderByReportedAtDesc(
            MaintenanceRequest.MaintenanceStatus status);

    List<MaintenanceRequest> findByAssetIdOrderByReportedAtDesc(Long assetId);

    /** البحث العام (FR-219): العنوان أو الوصف أو اسم الأصل أو معرفه — لمن يرى كل البلاغات. */
    Page<MaintenanceRequest> findByTitleContainingIgnoreCaseOrDescriptionContainingIgnoreCaseOrAsset_NameContainingIgnoreCaseOrAsset_AssetTagContainingIgnoreCase(
            String title, String description, String assetName, String assetTag, Pageable pageable);
}
