import type { CaseView } from '../api/types';

// Everything a defence preview depends on, as one comparable string. A preview stores
// the basis it was built from; if the current basis differs, the preview is out of date.
// Derived on every render rather than tracked with effects, so it can't drift.
//
// This is only the screen's early warning. The server's fingerprint check (409) is what
// actually stops stale content from being approved.
export function previewBasis(caseView: CaseView, selectedEvidenceIds: string[]): string {
  const { dispute, tillReceipt, evidence } = caseView;
  return JSON.stringify({
    selectedEvidenceIds: [...selectedEvidenceIds].sort(),
    disputeUpdatedAt: dispute.updatedAt,
    defenceText: dispute.defenceText,
    tillReceipt: [tillReceipt.status, tillReceipt.receipt?.id],
    evidence: evidence.map(({ id, observationText, documentedTransactionReference, showsServiceDelivered }) => [
      id,
      observationText,
      documentedTransactionReference,
      showsServiceDelivered,
    ]),
  });
}
