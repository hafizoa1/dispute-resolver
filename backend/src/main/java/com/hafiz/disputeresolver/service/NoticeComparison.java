package com.hafiz.disputeresolver.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.hafiz.disputeresolver.dto.CreateDisputeRequest;
import com.hafiz.disputeresolver.model.Dispute;

// Compares a notice that reuses a provider case ID with the case already recorded for it.
// "Material" means anything that changes which payment is disputed, for how much, why,
// or by when. The free-text description is not compared.
final class NoticeComparison {

    private NoticeComparison() {
    }

    static List<String> differences(Dispute existing, CreateDisputeRequest notice) {
        List<String> differences = new ArrayList<>();
        compare(differences, "transactionReference", existing.getTransactionReference(), notice.transactionReference());
        compare(differences, "rrn", existing.getRrn(), notice.rrn());
        compare(differences, "originalTransactionDate", existing.getOriginalTransactionDate(),
                notice.originalTransactionDate());
        compare(differences, "amountMinor", existing.getAmountMinor(), notice.amountMinor());
        compare(differences, "currency", existing.getCurrency(), notice.currency());
        compare(differences, "reasonCode", existing.getReasonCode(), notice.reasonCode());
        compare(differences, "customerClaim", existing.getCustomerClaim(), notice.customerClaim());
        compare(differences, "responseDueAt", existing.getResponseDueAt(), notice.responseDueAt());
        return differences;
    }

    private static void compare(List<String> differences, String field, Object recorded, Object received) {
        if (!Objects.equals(recorded, received)) {
            differences.add(field + ": case has " + recorded + ", this notice has " + received);
        }
    }
}
