import { useState } from 'react';
import type { CaseView, Review } from '../api/types';
import { disputeLabel } from '../lib/dispute';
import { caseBasis } from '../lib/previewBasis';
import { useDefenceDraft } from '../lib/useDefenceDraft';
import { AmountsPanel } from './AmountsPanel';
import { ApprovalPanel, type HeldPreview } from './ApprovalPanel';
import { Breadcrumbs } from './Breadcrumbs';
import { DefenceEditor } from './DefenceEditor';
import { DisputeSummary } from './DisputeSummary';
import { EvidenceSection } from './EvidenceSection';
import { NextSteps } from './NextSteps';
import { ReviewPanel } from './ReviewPanel';

interface CaseWorkspaceProps {
  caseView: CaseView;
  review: Review;
}

// Owns the state shared across sections: the unsaved defence draft, the evidence chosen
// for the defence, and the preview being considered. Whether that preview is out of date
// is computed on every render, never stored.
export function CaseWorkspace({ caseView, review }: CaseWorkspaceProps) {
  const { dispute, evidence, tillReceipt } = caseView;
  const { id: disputeId, defenceText } = dispute;
  const { evidenceCitations } = review;
  const savedDefence = defenceText ?? '';

  const defence = useDefenceDraft(savedDefence);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [heldPreview, setHeldPreview] = useState<HeldPreview | null>(null);

  function toggleSelected(evidenceId: string) {
    setSelectedIds((current) => {
      if (current.includes(evidenceId)) {
        return current.filter((id) => id !== evidenceId);
      }
      return [...current, evidenceId];
    });
  }

  return (
    <div className="stack">
      <Breadcrumbs crumbs={[{ label: 'Disputes', to: '/' }, { label: disputeLabel(dispute) }]} />
      <DisputeSummary dispute={dispute} />
      <NextSteps dispute={dispute} tillReceipt={tillReceipt} citations={evidenceCitations} selectedIds={selectedIds} />
      <AmountsPanel caseView={caseView} />
      <ReviewPanel review={review} />
      <EvidenceSection
        dispute={dispute}
        evidence={evidence}
        citations={evidenceCitations}
        selectedIds={selectedIds}
        onToggleSelected={toggleSelected}
      />
      <DefenceEditor disputeId={disputeId} defence={defence} />
      <ApprovalPanel
        disputeId={disputeId}
        evidence={evidence}
        selectedIds={selectedIds}
        currentBasis={caseBasis(caseView, selectedIds)}
        defence={defence}
        heldPreview={heldPreview}
        onHeldPreviewChange={setHeldPreview}
      />
    </div>
  );
}
