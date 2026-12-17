package com.hafiz.disputeresolver.exception;

import java.util.UUID;

import lombok.Getter;

@Getter
public class ProviderCaseIdInUseException extends RuntimeException {

    private final UUID disputeId;

    public ProviderCaseIdInUseException(String providerDisputeReference, UUID disputeId) {
        super("Provider case ID " + providerDisputeReference + " already belongs to dispute " + disputeId + ".");
        this.disputeId = disputeId;
    }
}
