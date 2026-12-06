package com.oudda.repository;

import com.oudda.model.BorrowingExtension;
import com.oudda.model.BorrowingRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BorrowingExtensionRepository extends JpaRepository<BorrowingExtension, Long> {

    List<BorrowingExtension> findByBorrowingRecordOrderByCreatedAtDesc(BorrowingRecord record);

    boolean existsByBorrowingRecordAndStatus(BorrowingRecord record,
                                             BorrowingExtension.ExtensionStatus status);

    long countByBorrowingRecordAndStatus(BorrowingRecord record,
                                         BorrowingExtension.ExtensionStatus status);
}
