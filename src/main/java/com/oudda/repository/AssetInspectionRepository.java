package com.oudda.repository;

import com.oudda.model.AssetInspection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AssetInspectionRepository extends JpaRepository<AssetInspection, Long> {

    /** كل فحوصات أصل مرتبة بالأحدث — لصفحة الأصل وعرض سجل الفحوصات (FR-132). */
    List<AssetInspection> findByAssetIdOrderByInspectedAtDesc(Long assetId);

    List<AssetInspection> findByInspectedByIdOrderByInspectedAtDesc(Long userId);

    List<AssetInspection> findByBorrowingRecordIdOrderByInspectedAtDesc(Long recordId);

    List<AssetInspection> findByMaintenanceRequestIdOrderByInspectedAtDesc(Long requestId);
}
