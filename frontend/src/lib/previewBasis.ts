import type { CaseView, DefencePreview } from '../api/types';

// A preview is current when what it shows is what the case shows now. Both sides are
// reduced to the same comparable string: the selected evidence (and its observations),
// the saved defence, the dispute's version, and the till receipt match.
//
// Comparing against the preview's own content - rather than a snapshot taken when the
// button was clicked - means a preview built right after saving the defence is current,
// and any later edit, in this tab or another, makes it out of date.
//
// This is only the screen's early warning. The server's fingerprint check (409) is what
// actually stops stale content from being approved.

interface EvidenceBasis {
  id: string;
  observationText: string | null;
  documentedTransactionReference: string | null;
  showsServiceDelivered: boolean | null;
}

interface Basis {
  disputeUpdatedAt: string;
  defenceText: string | null;
  tillReceiptStatus: string;
  tillReceiptId: string | null;
  selectedEvidence: EvidenceBasis[];
}

function serialise(basis: Basis): string {
  const selectedEvidence = [...basis.selectedEvidence].sort((a, b) => a.id.localeCompare(b.id));
  return JSON.stringify({ ...basis, selectedEvidence });
}

export function caseBasis(caseView: CaseView, selectedEvidenceIds: string[]): string {
  const { dispute, tillReceipt, evidence } = caseView;
  const selected = evidence.filter(({ id }) => selectedEvidenceIds.includes(id));
  return serialise({
    disputeUpdatedAt: dispute.updatedAt,
    defenceText: dispute.defenceText,
    tillReceiptStatus: tillReceipt.status,
    tillReceiptId: tillReceipt.receipt?.id ?? null,
    selectedEvidence: selected.map(({ id, observationText, documentedTransactionReference, showsServiceDelivered }) => ({
      id, observationText, documentedTransactionReference, showsServiceDelivered,
    })),
  });
}

export function previewBasis(preview: DefencePreview): string {
  const { dispute, tillReceipt, evidence } = preview;
  return serialise({
    disputeUpdatedAt: dispute.updatedAt,
    defenceText: dispute.defenceText,
    tillReceiptStatus: tillReceipt.status,
    tillReceiptId: tillReceipt.receipt?.id ?? null,
    selectedEvidence: evidence.map(
      ({ evidenceId, observationText, documentedTransactionReference, showsServiceDelivered }) => ({
        id: evidenceId, observationText, documentedTransactionReference, showsServiceDelivered,
      }),
    ),
  });
}
