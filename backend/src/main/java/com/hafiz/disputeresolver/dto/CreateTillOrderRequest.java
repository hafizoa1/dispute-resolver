package com.hafiz.disputeresolver.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

// Synthetic till-order seed (demo profile only). Always written into the configured business.
// cardAmountMinor + cashAmountMinor must equal totalMinor. Both card references are only
// accepted when part of the order was paid by card:
//   cardTransactionReference - the provider's reference the till recorded afterwards (DR-03)
//   cardPaymentReference     - the card payment attempt's merchantReference, recorded at
//                              checkout (DR-03B); unique per business
public record CreateTillOrderRequest(
        @NotBlank String orderNumber,
        @NotNull @Positive Long totalMinor,
        @NotNull @PositiveOrZero Long cardAmountMinor,
        @NotNull @PositiveOrZero Long cashAmountMinor,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO 4217 code, e.g. NGN") String currency,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String cardTransactionReference,
        @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank") String cardPaymentReference,
        Instant closedAt) {
}
