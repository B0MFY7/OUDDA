package com.oudda.repository;

import com.oudda.model.Asset;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BorrowingRecordRepository extends JpaRepository<BorrowingRecord, Long> {
    long countByStatus(BorrowingRecord.RecordStatus status);
    long countByBorrowerAndStatus(User borrower, BorrowingRecord.RecordStatus status);

    /** سجل الإعارة الناتج عن طلب معتمد (FR-111) — علاقة واحد-لواحد. */
    Optional<BorrowingRecord> findByRequest(BorrowingRequest request);

    /** منع التسليم المكرر لأصل في إعارة نشطة (FR-112). */
    Optional<BorrowingRecord> findByAssetAndStatus(Asset asset, BorrowingRecord.RecordStatus status);

    boolean existsByAssetAndStatus(Asset asset, BorrowingRecord.RecordStatus status);

    /** إعاراتي النشطة مرتبة بأقرب موعد إرجاع — للوحة الموظف (FR-032). */
    List<BorrowingRecord> findTop10ByBorrowerAndStatusOrderByDueAtAsc(User borrower,
                                                                      BorrowingRecord.RecordStatus status);

    /** «متأخر» مشتقة (§1.6): إعارة نشطة تجاوزت موعد إرجاعها. */
    long countByStatusAndDueAtBefore(BorrowingRecord.RecordStatus status, LocalDateTime dueAt);

    long countByBorrowerAndStatusAndDueAtBefore(User borrower, BorrowingRecord.RecordStatus status,
                                                LocalDateTime dueAt);
}
