package com.hafiz.disputeresolver.exception;

import java.util.UUID;

public class DisputeNotFoundException extends RuntimeException {

    public DisputeNotFoundException(UUID id) {
        this(id.toString());
    }

    // For an ID in the URL that isn't even a valid UUID: no dispute can have it, so it's
    // reported exactly like an unknown one.
    public DisputeNotFoundException(String rawId) {
        super("Dispute not found: " + rawId);
    }
}
