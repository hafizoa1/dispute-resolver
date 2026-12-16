import { useNavigate } from 'react-router-dom';
import { hasStatus } from '../api/client';
import { useApproveDefence, usePreviewDefence, useSaveDefence } from '../api/queries';
import type { DefencePreview, Evidence, EvidencePreviewItem } from '../api/types';
import { previewBasis } from '../lib/previewBasis';
import type { DefenceDraftControls } from '../lib/useDefenceDraft';
import { AttachmentPreview } from './AttachmentPreview';
import { BlockerList } from './BlockerList';
import { ErrorMessage } from './ErrorMessage';
import { TillReceiptCard } from './TillReceiptCard';

// A preview is kept together with the exact evidence it was built from. Approval always
// sends those, never the current selection, so the fingerprint and the evidence list
// can't come apart.
export interface HeldPreview {
  preview: DefencePreview;
  evidenceIds: string[];
}

interface ApprovalPanelProps {
  disputeId: string;
  evidence: Evidence[];
  selectedIds: string[];
  currentBasis: string;
  defence: DefenceDraftControls;
  heldPreview: HeldPreview | null;
  onHeldPreviewChange: (heldPreview: HeldPreview | null) => void;
}

// The preview is built from the saved defence, so unsaved text is saved first rather than
// leaving the merchant with a button that silently does nothing.
function previewButtonLabel(dirty: boolean): string {
  if (dirty) {
    return 'Save and preview defence';
  }
  return 'Preview defence';
}

function previewBlockedReason(defence: DefenceDraftControls): string | null {
  const { draft, conflict } = defence;
  if (conflict) {
    return 'Choose a defence version above first.';
  }
  if (draft.trim() === '') {
    return 'Write your defence above first.';
  }
  return null;
}

export function ApprovalPanel({
  disputeId, evidence, selectedIds, currentBasis, defence, heldPreview, onHeldPreviewChange,
}: ApprovalPanelProps) {
  const { draft, baseText, dirty, markSaving } = defence;
  const navigate = useNavigate();
  const saveDefence = useSaveDefence(disputeId);
  const previewDefence = usePreviewDefence(disputeId);
  const approveDefence = useApproveDefence(disputeId);
  const { isPending: savePending, error: saveError } = saveDefence;
  const { isPending: previewPending, error: previewError } = previewDefence;
  const { isPending: approvePending, error: approveError } = approveDefence;

  const blockedReason = previewBlockedReason(defence);
  // Any unsaved or conflicting text also makes a held preview out of date: approval must
  // always be of a fresh preview of what is actually saved.
  const stale = heldPreview !== null && (previewBasis(heldPreview.preview) !== currentBasis || dirty);

  async function handlePreview() {
    approveDefence.reset();
    const evidenceIds = [...selectedIds];
    if (dirty) {
      markSaving(draft);
      try {
        // Resolves after the case has been reloaded with the saved text.
        await saveDefence.mutateAsync({ defenceText: draft, expectedDefenceText: baseText });
      } catch {
        return; // shown below via saveError
      }
    }
    previewDefence.mutate(evidenceIds, {
      onSuccess: (preview) => onHeldPreviewChange({ preview, evidenceIds }),
    });
  }

  function handleApprove({ preview, evidenceIds }: HeldPreview) {
    approveDefence.mutate({ evidenceIds, fingerprint: preview.fingerprint }, {
      onSuccess: ({ id: approvalId }) => navigate(`/disputes/${disputeId}/approvals/${approvalId}`),
      onError: (error) => {
        if (hasStatus(error, 409)) {
          onHeldPreviewChange(null);
        }
      },
    });
  }

  return (
    <section>
      <h2>Preview and approve</h2>
      <p className="hint">{selectedIds.length} evidence item(s) selected.</p>
      <div className="row">
        <button
          type="button"
          onClick={handlePreview}
          disabled={blockedReason !== null || savePending || previewPending}
        >
          {previewButtonLabel(dirty)}
        </button>
        {blockedReason && <span className="hint">{blockedReason}</span>}
      </div>
      {saveError && <ErrorMessage error={saveError} />}
      {previewError && <ErrorMessage error={previewError} />}
      <ApprovalError error={approveError} />

      {heldPreview && (
        <>
          <PreviewDetails disputeId={disputeId} preview={heldPreview.preview} stale={stale} evidence={evidence} />
          <ApproveButton
            disabledReason={approveDisabledReason(heldPreview.preview, stale, approvePending)}
            onApprove={() => handleApprove(heldPreview)}
          />
        </>
      )}
    </section>
  );
}

function approveDisabledReason(preview: DefencePreview, stale: boolean, pending: boolean): string | null {
  if (pending) {
    return 'Approving…';
  }
  if (stale) {
    return 'This preview is out of date. Preview again.';
  }
  if (preview.approvalBlockers.length > 0) {
    return 'Approval is blocked. See above.';
  }
  return null;
}

function ApproveButton({ disabledReason, onApprove }: { disabledReason: string | null; onApprove: () => void }) {
  return (
    <div className="row">
      <button type="button" onClick={onApprove} disabled={disabledReason !== null}>Approve defence</button>
      {disabledReason && <span className="hint">{disabledReason}</span>}
    </div>
  );
}

// The server's answer is final: 409 = content changed since the preview, 422 = blocked.
// Either way nothing was approved.
function ApprovalError({ error }: { error: Error | null }) {
  if (!error) {
    return null;
  }
  if (hasStatus(error, 409)) {
    return (
      <p role="alert" className="error">
        The case changed after this preview (for example, edited in another tab). Nothing was approved.
        Check the case and preview again.
      </p>
    );
  }
  if (hasStatus(error, 422)) {
    return (
      <div role="alert" className="error">
        <p>Approval was refused. Nothing was saved.</p>
        <BlockerList blockers={error.problem.blockers ?? []} />
      </div>
    );
  }
  return <ErrorMessage error={error} />;
}

interface PreviewDetailsProps {
  disputeId: string;
  preview: DefencePreview;
  stale: boolean;
  evidence: Evidence[];
}

function PreviewDetails({ disputeId, preview, stale, evidence }: PreviewDetailsProps) {
  const { approvalBlockers, dispute, tillReceipt, evidence: previewEvidence, scopeDisclaimer } = preview;
  const contentTypes = new Map(evidence.map(({ id, contentType }) => [id, contentType]));

  return (
    <div className="card stack" data-stale={stale}>
      {stale && (
        <p className="warning" role="status">
          Out of date: the case or your selection changed since this preview.
        </p>
      )}
      <BlockerList blockers={approvalBlockers} />
      <h3>Defence text</h3>
      <blockquote>{dispute.defenceText}</blockquote>
      <TillReceiptCard lookup={tillReceipt} />
      <h3>Evidence included ({previewEvidence.length})</h3>
      <PreviewEvidenceList disputeId={disputeId} items={previewEvidence} contentTypes={contentTypes} />
      <p className="hint">{scopeDisclaimer}</p>
    </div>
  );
}

function PreviewEvidenceList({ disputeId, items, contentTypes }: {
  disputeId: string;
  items: EvidencePreviewItem[];
  contentTypes: Map<string, string | null>;
}) {
  if (items.length === 0) {
    return <p>No evidence selected.</p>;
  }
  return (
    <ul className="stack">
      {items.map((item) => (
        <AttachmentPreview
          key={item.evidenceId}
          disputeId={disputeId}
          item={item}
          contentType={contentTypes.get(item.evidenceId)}
        />
      ))}
    </ul>
  );
}
