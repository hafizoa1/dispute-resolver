package com.hafiz.disputeresolver.dto;

import jakarta.validation.constraints.NotBlank;

// Both text fields required when saving an observation at all - an optional
// documentedTransactionReference would defeat the point of having it.
// showsServiceDelivered is optional: the merchant's own declaration that this record
// shows the service was provided (null = not declared). Never verified by the system.
public record SaveObservationRequest(
        @NotBlank String observationText,
        @NotBlank String documentedTransactionReference,
        Boolean showsServiceDelivered) {
}
