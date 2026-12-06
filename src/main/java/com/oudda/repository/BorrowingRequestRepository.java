package com.oudda.repository;

import com.oudda.model.Asset;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BorrowingRequestRepository extends JpaRepository<BorrowingRequest, Long> {
    long countByStatus(BorrowingRequest.RequestStatus status);
    long countByRequesterAndStatus(User requester, BorrowingRequest.RequestStatus status);

    /** أحدث الطلبات المعلقة — للوحة المعتمِد ومدير المؤسسة (FR-036). */
    List<BorrowingRequest> findTop10ByStatusOrderByCreatedAtDesc(BorrowingRequest.RequestStatus status);

    /** أحدث طلبات مستخدم معين — للوحة الموظف «طلباتي» (FR-036). */
    List<BorrowingRequest> findTop10ByRequesterOrderByCreatedAtDesc(User requester);

    /** كل طلبات مستخدم مرتبة بالأحدث — لقائمة الاستعارة (FR-092: حسب النطاق). */
    List<BorrowingRequest> findByRequesterOrderByCreatedAtDesc(User requester);

    List<BorrowingRequest> findByStatusOrderByCreatedAtDesc(BorrowingRequest.RequestStatus status);

    /** الطلبات المعتمدة على أصل — للتحقق من التعارض مع استثناء المسلَّمة. */
    List<BorrowingRequest> findByAssetAndStatus(Asset asset, BorrowingRequest.RequestStatus status);

    /** البحث العام (FR-219): الغرض أو اسم الأصل أو معرفه — لمن يرى كل الطلبات. */
    Page<BorrowingRequest> findByPurposeContainingIgnoreCaseOrAsset_NameContainingIgnoreCaseOrAsset_AssetTagContainingIgnoreCase(
            String purpose, String assetName, String assetTag, Pageable pageable);
}
