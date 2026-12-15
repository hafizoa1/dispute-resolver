package com.hafiz.disputeresolver.till;

import java.util.List;
import java.util.stream.Collectors;

import com.hafiz.disputeresolver.dto.CreateTillOrderRequest;
import com.hafiz.disputeresolver.dto.DisputeResponse;
import com.hafiz.disputeresolver.dto.PaymentEventSummary;
import com.hafiz.disputeresolver.dto.TillOrderResponse;
import com.hafiz.disputeresolver.dto.TillReceiptLookup;
import com.hafiz.disputeresolver.moniepoint.WebhookException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class TillOrderService {

    // Synthetic status value, matching what the local webhook fixtures send. Confirm
    // against a real Moniepoint purchase before relying on it.
    static final String APPROVED = "APPROVED";

    private final TillOrderRepository tillOrderRepository;
    private final String businessId;

    public TillOrderService(TillOrderRepository tillOrderRepository,
            @Value("${app.moniepoint.business-id:}") String businessId) {
        this.tillOrderRepository = tillOrderRepository;
        this.businessId = businessId;
    }

    @Transactional
    public TillOrderResponse create(CreateTillOrderRequest request) {
        long business = configuredBusiness();
        if (Math.addExact(request.cardAmountMinor(), request.cashAmountMinor()) != request.totalMinor()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "cardAmountMinor + cashAmountMinor must equal totalMinor");
        }
        if (request.cardTransactionReference() != null && request.cardAmountMinor() == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "cardTransactionReference given but nothing was paid by card");
        }
        if (tillOrderRepository.existsByBusinessIdAndOrderNumber(business, request.orderNumber())) {
            throw duplicate(request.orderNumber());
        }
        TillOrder order = new TillOrder(business, request.orderNumber(), request.totalMinor(),
                request.cardAmountMinor(), request.cashAmountMinor(), request.currency(),
                request.cardTransactionReference(), request.closedAt());
        try {
            return TillOrderResponse.from(tillOrderRepository.saveAndFlush(order));
        } catch (DataIntegrityViolationException e) {
            throw duplicate(request.orderNumber()); // lost a race with a concurrent insert
        }
    }

    // dispute -> card payment: the payment events CaseService already scoped to this
    // business and the dispute's transaction reference. card payment -> till receipt: a
    // till order in this business that recorded that same card reference. Each link must
    // be present and unique; otherwise NEEDS_REVIEW.
    public TillReceiptLookup lookup(DisputeResponse dispute, List<PaymentEventSummary> paymentEvents,
            boolean paymentEventConflict) {
        String reference = dispute.transactionReference();
        if (paymentEvents.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute,
                    "No card payment is recorded in this business for transaction reference " + reference + ".");
        }
        if (paymentEventConflict) {
            return TillReceiptLookup.needsReview(dispute, "Card payment events for " + reference
                    + " disagree on amount or merchant reference, so the disputed payment cannot be identified.");
        }
        if (paymentEvents.stream().noneMatch(e -> APPROVED.equals(e.transactionStatus()))) {
            String statuses = paymentEvents.stream().map(e -> String.valueOf(e.transactionStatus())).distinct()
                    .collect(Collectors.joining(", "));
            return TillReceiptLookup.needsReview(dispute, "No " + APPROVED + " card payment is recorded for "
                    + reference + " (recorded status: " + statuses + ").");
        }
        List<TillOrder> orders = tillOrderRepository
                .findByBusinessIdAndCardTransactionReferenceOrderByOrderNumber(configuredBusiness(), reference);
        if (orders.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, "No till receipt in this business records card payment "
                    + reference + ". Receipts are linked only by the card reference the till recorded,"
                    + " never by amount or date.");
        }
        if (orders.size() > 1) {
            String numbers = orders.stream().map(TillOrder::getOrderNumber).collect(Collectors.joining(", "));
            return TillReceiptLookup.needsReview(dispute, orders.size() + " till receipts in this business record"
                    + " card payment " + reference + " (" + numbers + "); cannot tell which is the original.");
        }
        return TillReceiptLookup.matched(dispute, TillOrderResponse.from(orders.get(0)));
    }

    private long configuredBusiness() {
        if (businessId.isBlank()) {
            throw new WebhookException(HttpStatus.SERVICE_UNAVAILABLE, "Moniepoint business is not configured");
        }
        return Long.parseLong(businessId);
    }

    private ResponseStatusException duplicate(String orderNumber) {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Till order " + orderNumber + " already exists for this business");
    }
}
