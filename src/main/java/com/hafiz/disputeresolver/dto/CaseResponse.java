package com.hafiz.disputeresolver.dto;

import java.util.List;

// paymentEventConflict is true only when two events disagree on a field they
// both actually have a value for - a missing field on one side is unknown,
// never a mismatch. No resolved payment "status" is exposed: the caller reads the
// raw history and the conflict flag and decides what it means.
// tillReceipt is the one resolved link: dispute -> card payment -> till receipt,
// MATCHED only when every link is explicit and unique, otherwise NEEDS_REVIEW.
public record CaseResponse(DisputeResponse dispute, List<PaymentEventSummary> paymentEvents,
        boolean paymentEventConflict, TillReceiptLookup tillReceipt, List<EvidenceResponse> evidence) {
}
