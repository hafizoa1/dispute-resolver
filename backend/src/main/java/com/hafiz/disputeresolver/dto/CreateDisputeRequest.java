package com.hafiz.disputeresolver.dto;

import java.time.Instant;
import java.time.LocalDate;

import com.hafiz.disputeresolver.model.DisputeReason;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

// A dispute notice identifies the card payment either by the provider's
// transactionReference (DR-01/DR-03) or by RRN + original transaction date (DR-03B,
// synthetic format). Neither is required here: a notice missing its identifier is still
// recorded, and the till receipt lookup reports it as needing review.
public record CreateDisputeRequest(
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String transactionReference,
        @NotNull @Positive Long amountMinor,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO 4217 code, e.g. GBP") String currency,
        @NotBlank String description,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String providerDisputeReference,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String customerClaim,
        Instant responseDueAt,
        DisputeReason reasonCode,
        @Pattern(regexp = Rrn.PATTERN, message = Rrn.MESSAGE) String rrn,
        LocalDate originalTransactionDate) {
}
