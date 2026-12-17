package com.hafiz.disputeresolver.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "disputes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Dispute {

    @Id
    private UUID id;

    // The provider's transactionReference. Null for a notice that identifies the payment
    // by RRN and original transaction date instead (see rrn below).
    @Column(columnDefinition = "text")
    private String transactionReference;

    @Column(nullable = false)
    private Long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DisputeStatus status;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(columnDefinition = "text")
    private String providerDisputeReference;

    @Column(columnDefinition = "text")
    private String customerClaim;

    private Instant responseDueAt;

    // The merchant's own free-text defence, saved verbatim - never generated or
    // rewritten here. Nullable: a dispute has none until the merchant saves one.
    @Column(columnDefinition = "text")
    private String defenceText;

    // Nullable: disputes created before this field (or without a structured reason in
    // the notice) have none, and get no reason-specific approval rule.
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private DisputeReason reasonCode;

    // From an RRN-based notice (synthetic format): the card payment's retrieval reference
    // number, kept as text so leading zeros survive, and its original transaction date.
    @Column(columnDefinition = "text")
    private String rrn;

    private LocalDate originalTransactionDate;

    // M05B: set when a later notice with this provider case ID arrived with different
    // details. The case itself is never overwritten by such a notice.
    @Column(columnDefinition = "text")
    private String noticeConflict;

    private Instant noticeConflictAt;

    public Dispute(String transactionReference, Long amountMinor, String currency, String description) {
        this.id = UUID.randomUUID();
        this.transactionReference = transactionReference;
        this.amountMinor = amountMinor;
        this.currency = currency;
        this.description = description;
        this.status = DisputeStatus.OPEN;
    }

    public void correctDetails(String transactionReference, Long amountMinor, String currency, String description) {
        if (transactionReference != null) {
            this.transactionReference = transactionReference;
        }
        if (amountMinor != null) {
            this.amountMinor = amountMinor;
        }
        if (currency != null) {
            this.currency = currency;
        }
        if (description != null) {
            this.description = description;
        }
    }

    // Shared by create (where an omitted field simply stays null) and update (where it
    // must stay whatever it already was) - both are "if supplied, set" against a target
    // that starts out null for a fresh dispute, so one method covers both call sites.
    public void recordProviderCaseDetails(String providerDisputeReference, String customerClaim,
            Instant responseDueAt) {
        if (providerDisputeReference != null) {
            this.providerDisputeReference = providerDisputeReference;
        }
        if (customerClaim != null) {
            this.customerClaim = customerClaim;
        }
        if (responseDueAt != null) {
            this.responseDueAt = responseDueAt;
        }
    }

    // "If supplied, set" - same create/update sharing as recordProviderCaseDetails.
    public void recordOriginalPayment(String rrn, LocalDate originalTransactionDate) {
        if (rrn != null) {
            this.rrn = rrn;
        }
        if (originalTransactionDate != null) {
            this.originalTransactionDate = originalTransactionDate;
        }
    }

    // Dedicated save action, not a partial update - the merchant always sends the
    // full text, and resaving simply overwrites whatever draft was there before.
    // "If supplied, set" - same create/update sharing as recordProviderCaseDetails.
    public void recordReason(DisputeReason reasonCode) {
        if (reasonCode != null) {
            this.reasonCode = reasonCode;
        }
    }

    public void recordDefenceText(String defenceText) {
        this.defenceText = defenceText;
    }

    public void flagNoticeConflict(String differences, Instant receivedAt) {
        this.noticeConflict = differences;
        this.noticeConflictAt = receivedAt;
    }
}
