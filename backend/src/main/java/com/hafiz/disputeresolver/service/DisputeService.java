package com.hafiz.disputeresolver.service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.hafiz.disputeresolver.dto.CreateDisputeRequest;
import com.hafiz.disputeresolver.dto.DisputeResponse;
import com.hafiz.disputeresolver.dto.NoticeIntake;
import com.hafiz.disputeresolver.dto.NoticeIntake.Outcome;
import com.hafiz.disputeresolver.dto.SaveDefenceRequest;
import com.hafiz.disputeresolver.dto.UpdateDisputeRequest;
import com.hafiz.disputeresolver.exception.DefenceEditConflictException;
import com.hafiz.disputeresolver.exception.DisputeNotFoundException;
import com.hafiz.disputeresolver.exception.ProviderCaseIdInUseException;
import com.hafiz.disputeresolver.model.Dispute;
import com.hafiz.disputeresolver.model.DisputeStatus;
import com.hafiz.disputeresolver.repository.DisputeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DisputeService {

    private final DisputeRepository disputeRepository;

    // M05B: one case per provider case ID. A replay returns the existing case; a notice
    // reusing the ID with materially different details flags the case instead of
    // overwriting it. A notice without a case ID always creates a case: nothing is
    // inferred from the RRN, payment or amount. Different case IDs on the same payment
    // stay separate cases.
    @Transactional
    public NoticeIntake create(CreateDisputeRequest request) {
        String providerCaseId = request.providerDisputeReference();
        if (providerCaseId == null) {
            return new NoticeIntake(Outcome.CREATED, record(request), List.of());
        }
        disputeRepository.lockProviderDisputeReference(providerCaseId);
        Optional<Dispute> existing = disputeRepository.findByProviderDisputeReference(providerCaseId);
        if (existing.isEmpty()) {
            return new NoticeIntake(Outcome.CREATED, record(request), List.of());
        }
        Dispute dispute = existing.get();
        List<String> differences = NoticeComparison.differences(dispute, request);
        if (differences.isEmpty()) {
            return new NoticeIntake(Outcome.REPLAYED, DisputeResponse.from(dispute), List.of());
        }
        dispute.flagNoticeConflict(String.join("; ", differences), Instant.now());
        return new NoticeIntake(Outcome.CONFLICT, DisputeResponse.from(disputeRepository.saveAndFlush(dispute)),
                differences);
    }

    private DisputeResponse record(CreateDisputeRequest request) {
        Dispute dispute = new Dispute(request.transactionReference(), request.amountMinor(), request.currency(),
                request.description());
        dispute.recordProviderCaseDetails(request.providerDisputeReference(), request.customerClaim(),
                request.responseDueAt());
        dispute.recordReason(request.reasonCode());
        dispute.recordOriginalPayment(request.rrn(), request.originalTransactionDate());
        return DisputeResponse.from(disputeRepository.saveAndFlush(dispute));
    }

    public DisputeResponse getById(UUID id) {
        return DisputeResponse.from(findDispute(id));
    }

    public List<DisputeResponse> list(DisputeStatus status) {
        List<Dispute> disputes = status == null
                ? disputeRepository.findAllByOrderByCreatedAtDesc()
                : disputeRepository.findByStatusOrderByCreatedAtDesc(status);
        return disputes.stream().map(DisputeResponse::from).toList();
    }

    @Transactional
    public DisputeResponse update(UUID id, UpdateDisputeRequest request) {
        Dispute dispute = findDispute(id);
        claimProviderCaseId(dispute, request.providerDisputeReference());
        dispute.correctDetails(request.transactionReference(), request.amountMinor(), request.currency(),
                request.description());
        dispute.recordProviderCaseDetails(request.providerDisputeReference(), request.customerClaim(),
                request.responseDueAt());
        dispute.recordReason(request.reasonCode());
        dispute.recordOriginalPayment(request.rrn(), request.originalTransactionDate());
        return DisputeResponse.from(disputeRepository.saveAndFlush(dispute));
    }

    @Transactional
    public DisputeResponse saveDefence(UUID id, SaveDefenceRequest request) {
        Dispute dispute = disputeRepository.findByIdForUpdate(id).orElseThrow(() -> new DisputeNotFoundException(id));
        String expected = request.expectedDefenceText();
        String current = Objects.requireNonNullElse(dispute.getDefenceText(), "");
        if (expected != null && !expected.equals(current)) {
            throw new DefenceEditConflictException(id);
        }
        dispute.recordDefenceText(request.defenceText());
        return DisputeResponse.from(disputeRepository.saveAndFlush(dispute));
    }

    // A correction may not move a case onto a provider case ID another case already has.
    private void claimProviderCaseId(Dispute dispute, String providerCaseId) {
        if (providerCaseId == null || providerCaseId.equals(dispute.getProviderDisputeReference())) {
            return;
        }
        disputeRepository.lockProviderDisputeReference(providerCaseId);
        Optional<Dispute> owner = disputeRepository.findByProviderDisputeReference(providerCaseId);
        if (owner.isPresent()) {
            throw new ProviderCaseIdInUseException(providerCaseId, owner.get().getId());
        }
    }

    Dispute findDispute(UUID id) {
        return disputeRepository.findById(id).orElseThrow(() -> new DisputeNotFoundException(id));
    }
}
