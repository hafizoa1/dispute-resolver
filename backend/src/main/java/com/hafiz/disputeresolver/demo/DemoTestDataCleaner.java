package com.hafiz.disputeresolver.demo;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Demo-only: deletes the records a labelled browser test run created. Every simulator
// preset run with a label puts it in all of its references (case ID, order number, card
// payment references), so the label alone finds them. Data without a label - including
// anything made by clicking the simulator by hand - is never matched.
@Profile("demo")
@Component
public class DemoTestDataCleaner {

    public record Removed(List<UUID> disputeIds, int evidence, int approvals, int tillOrders, int payments) {
    }

    private final JdbcTemplate jdbc;

    public DemoTestDataCleaner(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // The label is validated by the caller (letters and digits only), so it can't carry
    // LIKE wildcards.
    @Transactional
    public Removed remove(String runLabel) {
        String pattern = "%" + runLabel + "%";
        List<UUID> disputeIds = jdbc.queryForList(
                "SELECT id FROM disputes WHERE provider_dispute_reference LIKE ? OR transaction_reference LIKE ?",
                UUID.class, pattern, pattern);
        int evidence = 0;
        int approvals = 0;
        for (UUID disputeId : disputeIds) {
            evidence += jdbc.update("DELETE FROM evidence WHERE dispute_id = ?", disputeId);
            approvals += jdbc.update("DELETE FROM defence_approvals WHERE dispute_id = ?", disputeId);
            jdbc.update("DELETE FROM disputes WHERE id = ?", disputeId);
        }
        int tillOrders = jdbc.update("""
                DELETE FROM till_orders
                WHERE order_number LIKE ? OR card_transaction_reference LIKE ? OR card_payment_reference LIKE ?
                """, pattern, pattern, pattern);
        int payments = jdbc.update(
                "DELETE FROM moniepoint_purchase_events WHERE transaction_reference LIKE ? OR merchant_reference LIKE ?",
                pattern, pattern);
        return new Removed(disputeIds, evidence, approvals, tillOrders, payments);
    }
}
