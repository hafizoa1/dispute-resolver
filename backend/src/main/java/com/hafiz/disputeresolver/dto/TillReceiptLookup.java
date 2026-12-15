package com.hafiz.disputeresolver.dto;

// Result of resolving dispute -> card payment -> till receipt within the configured
// business. MATCHED only when both links are explicit and unique; anything missing or
// ambiguous is NEEDS_REVIEW with a reason and no receipt - never a best guess.
//
// disputedCardAmountMinor is the dispute's own card amount; receipt.totalMinor is the
// whole order (which may include cash). They are reported side by side, never merged.
public record TillReceiptLookup(Status status, String reason, String cardTransactionReference,
        long disputedCardAmountMinor, String disputedCurrency, TillOrderResponse receipt) {

    public enum Status {
        MATCHED,
        NEEDS_REVIEW
    }

    public static TillReceiptLookup matched(DisputeResponse dispute, TillOrderResponse receipt) {
        return new TillReceiptLookup(Status.MATCHED, null, dispute.transactionReference(), dispute.amountMinor(),
                dispute.currency(), receipt);
    }

    public static TillReceiptLookup needsReview(DisputeResponse dispute, String reason) {
        return new TillReceiptLookup(Status.NEEDS_REVIEW, reason, dispute.transactionReference(),
                dispute.amountMinor(), dispute.currency(), null);
    }
}
