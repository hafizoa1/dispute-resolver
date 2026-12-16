package com.hafiz.disputeresolver.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.hafiz.disputeresolver.dto.CaseResponse;
import com.hafiz.disputeresolver.dto.DisputeResponse;
import com.hafiz.disputeresolver.dto.EvidenceResponse;
import com.hafiz.disputeresolver.dto.PaymentEventSummary;
import com.hafiz.disputeresolver.model.Dispute;
import com.hafiz.disputeresolver.moniepoint.MoniepointPurchaseEventQueryRepository;
import com.hafiz.disputeresolver.moniepoint.MoniepointPurchaseEventRecord;
import com.hafiz.disputeresolver.moniepoint.WebhookException;
import com.hafiz.disputeresolver.repository.EvidenceRepository;
import com.hafiz.disputeresolver.till.TillOrderService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CaseService {

    private final DisputeService disputeService;
    private final MoniepointPurchaseEventQueryRepository purchaseEventRepository;
    private final EvidenceRepository evidenceRepository;
    private final TillOrderService tillOrderService;
    private final String businessId;

    public CaseService(DisputeService disputeService, MoniepointPurchaseEventQueryRepository purchaseEventRepository,
            EvidenceRepository evidenceRepository, TillOrderService tillOrderService,
            @Value("${app.moniepoint.business-id:}") String businessId) {
        this.disputeService = disputeService;
        this.purchaseEventRepository = purchaseEventRepository;
        this.evidenceRepository = evidenceRepository;
        this.tillOrderService = tillOrderService;
        this.businessId = businessId;
    }

    public CaseResponse getCase(UUID disputeId) {
        if (businessId.isBlank()) {
            throw new WebhookException(HttpStatus.SERVICE_UNAVAILABLE, "Moniepoint business is not configured");
        }

        Dispute dispute = disputeService.findDispute(disputeId);

        List<MoniepointPurchaseEventRecord> events = findPaymentEvents(Long.parseLong(businessId), dispute);

        List<EvidenceResponse> evidence = evidenceRepository.findByDisputeIdOrderByUploadedAtAsc(disputeId).stream()
                .map(EvidenceResponse::from)
                .toList();

        DisputeResponse disputeResponse = DisputeResponse.from(dispute);
        List<PaymentEventSummary> paymentEvents = events.stream().map(PaymentEventSummary::from).toList();
        boolean conflict = hasConflict(events);
        return new CaseResponse(disputeResponse, paymentEvents, conflict,
                tillOrderService.lookup(disputeResponse, paymentEvents, conflict), evidence);
    }

    // The payment events for whatever identifier the notice gave, always within this
    // business: the provider transactionReference, else RRN + original transaction date.
    // A notice with neither (or an RRN without its date) has no candidate events at all.
    private List<MoniepointPurchaseEventRecord> findPaymentEvents(long business, Dispute dispute) {
        String transactionReference = dispute.getTransactionReference();
        String rrn = dispute.getRrn();
        LocalDate originalTransactionDate = dispute.getOriginalTransactionDate();

        if (transactionReference != null) {
            return purchaseEventRepository.findByBusinessIdAndTransactionReferenceOrderByReceivedAtAsc(business,
                    transactionReference);
        }
        if (rrn == null || originalTransactionDate == null) {
            return List.of();
        }
        return purchaseEventRepository.findByBusinessIdAndRrnAndTransactionDateOrderByReceivedAtAsc(business, rrn,
                originalTransactionDate);
    }

    // A conflict is two events disagreeing on a field they both actually have a
    // value for. amount_raw is NOT NULL in the schema, so it's always a known-vs-
    // known comparison; merchant_reference is nullable, so a missing value on
    // either side is unknown and never counted as a mismatch - and the webhook's
    // own field parsing (MoniepointWebhookService.optionalText) only returns null
    // for an absent/JSON-null field, not for an explicit "", so blank counts as
    // unknown too, not just null.
    private boolean hasConflict(List<MoniepointPurchaseEventRecord> events) {
        for (int i = 0; i < events.size(); i++) {
            for (int j = i + 1; j < events.size(); j++) {
                if (disagree(events.get(i), events.get(j))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean disagree(MoniepointPurchaseEventRecord a, MoniepointPurchaseEventRecord b) {
        if (a.getAmountRaw() != b.getAmountRaw()) {
            return true;
        }
        String merchantRefA = a.getMerchantReference();
        String merchantRefB = b.getMerchantReference();
        return isKnown(merchantRefA) && isKnown(merchantRefB) && !merchantRefA.equals(merchantRefB);
    }

    private boolean isKnown(String value) {
        return value != null && !value.isBlank();
    }
}
