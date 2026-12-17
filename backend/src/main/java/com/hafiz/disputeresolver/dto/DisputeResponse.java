package com.hafiz.disputeresolver.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hafiz.disputeresolver.model.Dispute;
import com.hafiz.disputeresolver.model.DisputeReason;
import com.hafiz.disputeresolver.model.DisputeStatus;

public record DisputeResponse(UUID id, String transactionReference, Long amountMinor, String currency,
        String description, DisputeStatus status, Instant createdAt, Instant updatedAt,
        String providerDisputeReference, String customerClaim, Instant responseDueAt, String defenceText,
        DisputeReason reasonCode, String rrn, LocalDate originalTransactionDate, String noticeConflict,
        Instant noticeConflictAt) {

    public static DisputeResponse from(Dispute dispute) {
        return new DisputeResponse(dispute.getId(), dispute.getTransactionReference(), dispute.getAmountMinor(),
                dispute.getCurrency(), dispute.getDescription(), dispute.getStatus(), dispute.getCreatedAt(),
                dispute.getUpdatedAt(), dispute.getProviderDisputeReference(), dispute.getCustomerClaim(),
                dispute.getResponseDueAt(), dispute.getDefenceText(), dispute.getReasonCode(), dispute.getRrn(),
                dispute.getOriginalTransactionDate(), dispute.getNoticeConflict(), dispute.getNoticeConflictAt());
    }

    // The identifier this dispute's notice gives for the card payment: the provider's
    // transactionReference when present, otherwise the RRN. Evidence observations declare
    // which payment they document by this value. Null when the notice carried neither.
    @JsonIgnore
    public String paymentReference() {
        if (transactionReference != null) {
            return transactionReference;
        }
        return rrn;
    }
}
