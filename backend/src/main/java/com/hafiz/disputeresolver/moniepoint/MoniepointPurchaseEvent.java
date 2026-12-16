package com.hafiz.disputeresolver.moniepoint;

import java.time.LocalDate;

// A provider event snapshot, not a verified service-delivery record or a final payment ledger.
// rrn/transactionDate are synthetic optional fields (DR-03B) until a real purchase event
// confirms what Moniepoint actually sends.
public record MoniepointPurchaseEvent(
        String webhookId,
        String providerEventId,
        long businessId,
        String transactionReference,
        String merchantReference,
        long amountRaw,
        String transactionStatus,
        String responseCode,
        String rrn,
        LocalDate transactionDate,
        String rawPayload,
        String payloadSha256) {
}
