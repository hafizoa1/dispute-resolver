package com.hafiz.disputeresolver.moniepoint;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

// Read-side only - distinct from MoniepointPurchaseEventRepository, which owns
// the write-path idempotent upsert and is left untouched.
public interface MoniepointPurchaseEventQueryRepository extends JpaRepository<MoniepointPurchaseEventRecord, UUID> {

    List<MoniepointPurchaseEventRecord> findByBusinessIdAndTransactionReferenceOrderByReceivedAtAsc(
            long businessId, String transactionReference);

    // Exact text match on the RRN (leading zeros significant) and the transaction date.
    List<MoniepointPurchaseEventRecord> findByBusinessIdAndRrnAndTransactionDateOrderByReceivedAtAsc(
            long businessId, String rrn, LocalDate transactionDate);
}
