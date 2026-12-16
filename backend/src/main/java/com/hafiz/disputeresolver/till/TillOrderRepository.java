package com.hafiz.disputeresolver.till;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TillOrderRepository extends JpaRepository<TillOrder, UUID> {

    boolean existsByBusinessIdAndOrderNumber(long businessId, String orderNumber);

    boolean existsByBusinessIdAndCardPaymentReference(long businessId, String cardPaymentReference);

    // Exact reference match within one business - never by amount or date.
    List<TillOrder> findByBusinessIdAndCardTransactionReferenceOrderByOrderNumber(long businessId,
            String cardTransactionReference);

    // The checkout link (DR-03B). Unique per business, so at most one order.
    Optional<TillOrder> findByBusinessIdAndCardPaymentReference(long businessId, String cardPaymentReference);
}
