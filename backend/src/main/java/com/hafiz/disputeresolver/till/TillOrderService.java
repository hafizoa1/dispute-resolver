package com.hafiz.disputeresolver.till;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.hafiz.disputeresolver.dto.CreateTillOrderRequest;
import com.hafiz.disputeresolver.dto.DisputeResponse;
import com.hafiz.disputeresolver.dto.PaymentEventSummary;
import com.hafiz.disputeresolver.dto.TillOrderResponse;
import com.hafiz.disputeresolver.dto.TillReceiptLookup;
import com.hafiz.disputeresolver.dto.TillReceiptLookup.MatchMethod;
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
        String orderNumber = request.orderNumber();
        String cardPaymentReference = request.cardPaymentReference();

        if (Math.addExact(request.cardAmountMinor(), request.cashAmountMinor()) != request.totalMinor()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "cardAmountMinor + cashAmountMinor must equal totalMinor");
        }
        requirePaidByCard(request, request.cardTransactionReference(), "cardTransactionReference");
        requirePaidByCard(request, cardPaymentReference, "cardPaymentReference");
        if (tillOrderRepository.existsByBusinessIdAndOrderNumber(business, orderNumber)) {
            throw duplicate(orderNumber);
        }
        if (cardPaymentReference != null
                && tillOrderRepository.existsByBusinessIdAndCardPaymentReference(business, cardPaymentReference)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Card payment attempt " + cardPaymentReference + " is already linked to another till order");
        }
        TillOrder order = new TillOrder(business, orderNumber, request.totalMinor(), request.cardAmountMinor(),
                request.cashAmountMinor(), request.currency(), request.cardTransactionReference(),
                cardPaymentReference, request.closedAt());
        try {
            return TillOrderResponse.from(tillOrderRepository.saveAndFlush(order));
        } catch (DataIntegrityViolationException e) {
            throw duplicate(orderNumber); // lost a race with a concurrent insert
        }
    }

    // The notice decides the path: a provider transactionReference keeps the DR-03 lookup;
    // without one, the payment is identified by RRN + original transaction date (DR-03B).
    // paymentEvents are the events CaseService already scoped to this business and to
    // that identifier.
    public TillReceiptLookup lookup(DisputeResponse dispute, List<PaymentEventSummary> paymentEvents,
            boolean paymentEventConflict) {
        if (dispute.transactionReference() != null) {
            return lookupByTransactionReference(dispute, paymentEvents, paymentEventConflict);
        }
        return lookupByRrn(dispute, paymentEvents);
    }

    // DR-03: dispute -> card payment by transactionReference; card payment -> a till
    // order in this business that recorded that same card reference.
    private TillReceiptLookup lookupByTransactionReference(DisputeResponse dispute,
            List<PaymentEventSummary> paymentEvents, boolean paymentEventConflict) {
        MatchMethod method = MatchMethod.TRANSACTION_REFERENCE;
        String reference = dispute.transactionReference();
        if (paymentEvents.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, method,
                    "No card payment is recorded in this business for transaction reference " + reference + ".");
        }
        if (paymentEventConflict) {
            return TillReceiptLookup.needsReview(dispute, method, "Card payment events for " + reference
                    + " disagree on amount or merchant reference, so the disputed payment cannot be identified.");
        }
        List<PaymentEventSummary> approved = approvedEvents(paymentEvents);
        if (approved.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, method, "No " + APPROVED + " card payment is recorded for "
                    + reference + " (recorded status: " + statuses(paymentEvents) + ").");
        }
        List<TillOrder> orders = tillOrderRepository
                .findByBusinessIdAndCardTransactionReferenceOrderByOrderNumber(configuredBusiness(), reference);
        if (orders.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, method, "No till receipt in this business records card"
                    + " payment " + reference + ". Receipts are linked only by the card reference the till"
                    + " recorded, never by amount or date.");
        }
        if (orders.size() > 1) {
            String numbers = orders.stream().map(TillOrder::getOrderNumber).collect(Collectors.joining(", "));
            return TillReceiptLookup.needsReview(dispute, method, orders.size() + " till receipts in this business"
                    + " record card payment " + reference + " (" + numbers + "); cannot tell which is the original.");
        }
        return TillReceiptLookup.matched(dispute, method, latest(approved), TillOrderResponse.from(orders.get(0)));
    }

    // DR-03B: step 1 - exactly one APPROVED card payment in this business with the
    // notice's RRN and original transaction date. Step 2 - that payment's merchantReference
    // (the card payment attempt) -> the till order that recorded it at checkout.
    // Never falls back to amount or time.
    private TillReceiptLookup lookupByRrn(DisputeResponse dispute, List<PaymentEventSummary> paymentEvents) {
        MatchMethod method = MatchMethod.RRN_AND_DATE;
        String rrn = dispute.rrn();
        LocalDate date = dispute.originalTransactionDate();
        if (rrn == null) {
            return TillReceiptLookup.needsReview(dispute, method, "The dispute notice has no RRN or provider"
                    + " transaction reference, so the disputed card payment can't be identified.");
        }
        if (date == null) {
            return TillReceiptLookup.needsReview(dispute, method, "The dispute notice has RRN " + rrn
                    + " but no original transaction date, so the disputed card payment can't be identified.");
        }
        Map<String, List<PaymentEventSummary>> approvedPayments = groupByPayment(approvedEvents(paymentEvents));
        if (approvedPayments.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, method, "No " + APPROVED + " card payment in this business"
                    + " has RRN " + rrn + " on " + date + ".");
        }
        if (approvedPayments.size() > 1) {
            return TillReceiptLookup.needsReview(dispute, method, approvedPayments.size() + " approved card payments"
                    + " in this business share RRN " + rrn + " on " + date + " ("
                    + String.join(", ", approvedPayments.keySet()) + "); cannot tell which was disputed.");
        }
        List<PaymentEventSummary> paymentSnapshots = approvedPayments.values().iterator().next();
        PaymentEventSummary payment = latest(paymentSnapshots);
        String paymentName = paymentName(payment);

        Set<String> attemptReferences = paymentSnapshots.stream()
                .map(PaymentEventSummary::merchantReference)
                .filter(reference -> reference != null && !reference.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (attemptReferences.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, method, "Card payment " + paymentName + " carries no card"
                    + " payment attempt reference (merchantReference), so it isn't linked to a till order.");
        }
        if (attemptReferences.size() > 1) {
            return TillReceiptLookup.needsReview(dispute, method, "Card payment " + paymentName + " was reported with"
                    + " different card payment attempt references (" + String.join(", ", attemptReferences)
                    + "); cannot tell which till order it belongs to.");
        }
        String attemptReference = attemptReferences.iterator().next();
        Optional<TillOrder> order = tillOrderRepository
                .findByBusinessIdAndCardPaymentReference(configuredBusiness(), attemptReference);
        if (order.isEmpty()) {
            return TillReceiptLookup.needsReview(dispute, method, "No till order in this business is linked to card"
                    + " payment attempt " + attemptReference + " (from card payment " + paymentName + ").");
        }
        return TillReceiptLookup.matched(dispute, method, payment, TillOrderResponse.from(order.get()));
    }

    // Events arrive ordered by receipt time, so the last one is the most recently received.
    private PaymentEventSummary latest(List<PaymentEventSummary> events) {
        return events.get(events.size() - 1);
    }

    private List<PaymentEventSummary> approvedEvents(List<PaymentEventSummary> paymentEvents) {
        return paymentEvents.stream().filter(event -> APPROVED.equals(event.transactionStatus())).toList();
    }

    // Repeat deliveries of one payment (same provider transactionReference) are one
    // payment, not several - only different payments make an RRN/date ambiguous.
    private Map<String, List<PaymentEventSummary>> groupByPayment(List<PaymentEventSummary> events) {
        return events.stream().collect(
                Collectors.groupingBy(this::paymentName, LinkedHashMap::new, Collectors.toList()));
    }

    // The provider's transactionReference when it has one; otherwise the event itself.
    private String paymentName(PaymentEventSummary event) {
        String transactionReference = event.transactionReference();
        if (transactionReference != null && !transactionReference.isBlank()) {
            return transactionReference;
        }
        return "event " + event.id();
    }

    private String statuses(List<PaymentEventSummary> paymentEvents) {
        return paymentEvents.stream().map(event -> String.valueOf(event.transactionStatus())).distinct()
                .collect(Collectors.joining(", "));
    }

    private void requirePaidByCard(CreateTillOrderRequest request, String reference, String fieldName) {
        if (reference != null && request.cardAmountMinor() == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    fieldName + " given but nothing was paid by card");
        }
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
