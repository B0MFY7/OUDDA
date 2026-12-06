package com.oudda.repository;

import com.oudda.model.AssetHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AssetHistoryRepository extends JpaRepository<AssetHistory, Long> {
    List<AssetHistory> findByAssetIdOrderByEventAtDesc(Long assetId);

    /** البحث العام (FR-220): الوصف أو نوع الحدث — للمخولين فقط (HISTORY_VIEW). */
    Page<AssetHistory> findByDescriptionContainingIgnoreCaseOrEventTypeContainingIgnoreCase(
            String description, String eventType, Pageable pageable);
}
