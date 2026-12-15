package com.hafiz.disputeresolver.till;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TillOrderRepository extends JpaRepository<TillOrder, UUID> {

    boolean existsByBusinessIdAndOrderNumber(long businessId, String orderNumber);

    // Exact reference match within one business - never by amount or date.
    List<TillOrder> findByBusinessIdAndCardTransactionReferenceOrderByOrderNumber(long businessId,
            String cardTransactionReference);
}
