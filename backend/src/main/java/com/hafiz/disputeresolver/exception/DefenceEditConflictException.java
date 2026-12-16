package com.hafiz.disputeresolver.exception;

import java.util.UUID;

// A defence save was based on text that is no longer the saved defence: someone saved a
// newer version in the meantime. Nothing is saved; the caller must reconcile first.
public class DefenceEditConflictException extends RuntimeException {

    public DefenceEditConflictException(UUID disputeId) {
        super("The saved defence for dispute " + disputeId + " changed since this edit began; nothing was saved.");
    }
}
