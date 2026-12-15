package com.hafiz.disputeresolver.model;

// Structured reason from the dispute notice, separate from the free-text customerClaim.
// Reason-specific approval rules key off this field only, never off claim wording.
// Synthetic values until a real provider dispute notice has been verified.
public enum DisputeReason {
    SERVICE_NOT_RECEIVED,
    OTHER
}
