package com.hafiz.disputeresolver.dto;

// Result of resolving dispute -> card payment -> till receipt within the configured
// business. MATCHED only when both links are explicit and unique; anything missing or
// ambiguous is NEEDS_REVIEW with a reason and no receipt - never a best guess.
//
// disputedCardAmountMinor is the dispute's own card amount; receipt.totalMinor is the
// whole order (which may include cash). They are reported side by side, never merged.
// matchedPayment is the approved card payment the receipt was reached through.
public record TillReceiptLookup(Status status, MatchMethod matchMethod, String reason,
        String cardTransactionReference, long disputedCardAmountMinor, String disputedCurrency,
        PaymentEventSummary matchedPayment, TillOrderResponse receipt) {

    public enum Status {
        MATCHED,
        NEEDS_REVIEW
    }

    // Which identifiers the dispute notice gave, and therefore which links were followed.
    public enum MatchMethod {
        // DR-03: provider transactionReference -> till order that recorded that reference.
        TRANSACTION_REFERENCE,
        // DR-03B: RRN + original transaction date -> the payment's merchantReference ->
        // the till order that recorded that card payment attempt at checkout.
        RRN_AND_DATE
    }

    public static TillReceiptLookup matched(DisputeResponse dispute, MatchMethod matchMethod,
            PaymentEventSummary matchedPayment, TillOrderResponse receipt) {
        return new TillReceiptLookup(Status.MATCHED, matchMethod, null, matchedPayment.transactionReference(),
                dispute.amountMinor(), dispute.currency(), matchedPayment, receipt);
    }

    public static TillReceiptLookup needsReview(DisputeResponse dispute, MatchMethod matchMethod, String reason) {
        return new TillReceiptLookup(Status.NEEDS_REVIEW, matchMethod, reason, dispute.transactionReference(),
                dispute.amountMinor(), dispute.currency(), null, null);
    }
}
