package com.oudda.repository;

import com.oudda.model.Asset;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AssetRepository extends JpaRepository<Asset, Long> {
    Optional<Asset> findByAssetTag(String assetTag);
    Optional<Asset> findByQrCode(String qrCode);
    boolean existsByAssetTag(String assetTag);
    long countByStatus(Asset.AssetStatus status);

    /** البحث العام (FR-217): الاسم أو المعرف أو الرقم التسلسلي — بلا حساسية لحالة الأحرف. */
    Page<Asset> findByNameContainingIgnoreCaseOrAssetTagContainingIgnoreCaseOrSerialNumberContainingIgnoreCase(
            String name, String assetTag, String serialNumber, Pageable pageable);

    /** الأصول المتاحة للاستعارة — قائمة اختيار الأصل في نموذج الطلب (FR-087). */
    List<Asset> findByStatusOrderByNameAsc(Asset.AssetStatus status);

    /** الأصول غير الخارجة من الخدمة — للبلاغات والفحوصات (FR-134/125). */
    List<Asset> findByStatusNotOrderByNameAsc(Asset.AssetStatus status);
}
