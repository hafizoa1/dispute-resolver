package com.hafiz.disputeresolver.exception;

import java.util.List;
import java.util.UUID;

import lombok.Getter;

@Getter
public class ConflictingNoticeException extends RuntimeException {

    private final UUID disputeId;
    private final List<String> differences;

    public ConflictingNoticeException(UUID disputeId, List<String> differences) {
        super("A case with this provider case ID already exists with different details. It was flagged, not changed.");
        this.disputeId = disputeId;
        this.differences = differences;
    }
}
