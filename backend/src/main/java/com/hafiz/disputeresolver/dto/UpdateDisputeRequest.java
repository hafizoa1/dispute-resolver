package com.hafiz.disputeresolver.dto;

import java.time.Instant;
import java.time.LocalDate;

import com.hafiz.disputeresolver.model.DisputeReason;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

// Null fields are left unchanged, so the client only sends what it wants to edit.
public record UpdateDisputeRequest(
        @Pattern(regexp = ".*\\S.*", message = "must not be blank") String transactionReference,
        @Positive Long amountMinor,
        @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO 4217 code, e.g. GBP") String currency,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String description,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String providerDisputeReference,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String customerClaim,
        Instant responseDueAt,
        DisputeReason reasonCode,
        @Pattern(regexp = Rrn.PATTERN, message = Rrn.MESSAGE) String rrn,
        LocalDate originalTransactionDate) {
}
