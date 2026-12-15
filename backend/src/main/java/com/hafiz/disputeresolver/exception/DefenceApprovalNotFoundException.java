package com.hafiz.disputeresolver.exception;

import java.util.UUID;

// Also thrown when the approval exists but belongs to a different dispute than
// the one in the URL - same "collapse into 404" precedent as EvidenceNotFoundException.
public class DefenceApprovalNotFoundException extends RuntimeException {

    public DefenceApprovalNotFoundException(UUID id) {
        this(id.toString());
    }

    // For an ID in the URL that isn't a valid UUID - reported like an unknown one.
    public DefenceApprovalNotFoundException(String rawId) {
        super("Defence approval not found: " + rawId);
    }
}
