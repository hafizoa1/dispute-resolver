package com.hafiz.disputeresolver.dto;

import java.time.Instant;
import java.util.UUID;

import com.hafiz.disputeresolver.till.TillOrder;

public record TillOrderResponse(UUID id, String orderNumber, long totalMinor, long cardAmountMinor,
        long cashAmountMinor, String currency, String cardTransactionReference, String cardPaymentReference,
        Instant closedAt) {

    public static TillOrderResponse from(TillOrder order) {
        return new TillOrderResponse(order.getId(), order.getOrderNumber(), order.getTotalMinor(),
                order.getCardAmountMinor(), order.getCashAmountMinor(), order.getCurrency(),
                order.getCardTransactionReference(), order.getCardPaymentReference(), order.getClosedAt());
    }
}
