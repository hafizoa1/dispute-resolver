package com.hafiz.disputeresolver.exception;

import java.util.List;
import java.util.UUID;

import lombok.Getter;

// Thrown when the preview is current but the content does not meet a reason-specific
// approval rule (see DefencePreview.approvalBlockers). Nothing is saved.
@Getter
public class DefenceApprovalBlockedException extends RuntimeException {

    private final List<String> blockers;

    public DefenceApprovalBlockedException(UUID disputeId, List<String> blockers) {
        super("Defence for dispute " + disputeId + " cannot be approved with the selected records");
        this.blockers = blockers;
    }
}
