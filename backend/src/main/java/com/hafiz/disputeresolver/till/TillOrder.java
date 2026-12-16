package com.hafiz.disputeresolver.till;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

// A merchant's own till record of one order: the receipt total and how it was paid.
// cardTransactionReference is the card payment reference the till recorded - the only
// thing that links this receipt to a card payment. Synthetic field names (DR-03) until
// a real merchant sale has been verified.
@Entity
@Table(name = "till_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TillOrder {

    @Id
    private UUID id;

    @Column(nullable = false)
    private long businessId;

    @Column(nullable = false, columnDefinition = "text")
    private String orderNumber;

    @Column(nullable = false)
    private long totalMinor;

    @Column(nullable = false)
    private long cardAmountMinor;

    @Column(nullable = false)
    private long cashAmountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(columnDefinition = "text")
    private String cardTransactionReference;

    // The card payment attempt's merchantReference, recorded at checkout when the card
    // part of the order was sent to the terminal (DR-03B). Only the card part has one, so
    // the cash part can never be matched to a card dispute.
    @Column(columnDefinition = "text")
    private String cardPaymentReference;

    private Instant closedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public TillOrder(long businessId, String orderNumber, long totalMinor, long cardAmountMinor,
            long cashAmountMinor, String currency, String cardTransactionReference, String cardPaymentReference,
            Instant closedAt) {
        this.id = UUID.randomUUID();
        this.businessId = businessId;
        this.orderNumber = orderNumber;
        this.totalMinor = totalMinor;
        this.cardAmountMinor = cardAmountMinor;
        this.cashAmountMinor = cashAmountMinor;
        this.currency = currency;
        this.cardTransactionReference = cardTransactionReference;
        this.cardPaymentReference = cardPaymentReference;
        this.closedAt = closedAt;
    }
}
