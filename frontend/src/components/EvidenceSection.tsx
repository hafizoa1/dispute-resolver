import type { Dispute, Evidence, EvidenceCitation } from '../api/types';
import { EvidenceItem } from './EvidenceItem';
import { UploadEvidenceForm } from './UploadEvidenceForm';

interface EvidenceSectionProps {
  dispute: Dispute;
  evidence: Evidence[];
  citations: EvidenceCitation[];
  selectedIds: string[];
  onToggleSelected: (evidenceId: string) => void;
}

export function EvidenceSection({ dispute, evidence, citations, selectedIds, onToggleSelected }: EvidenceSectionProps) {
  return (
    <section>
      <h2>Evidence</h2>
      <EvidenceList
        dispute={dispute}
        evidence={evidence}
        citations={citations}
        selectedIds={selectedIds}
        onToggleSelected={onToggleSelected}
      />
      <UploadEvidenceForm disputeId={dispute.id} />
    </section>
  );
}

function EvidenceList({ dispute, evidence, citations, selectedIds, onToggleSelected }: EvidenceSectionProps) {
  if (evidence.length === 0) {
    return <p>No evidence uploaded yet.</p>;
  }
  const citationsById = new Map(citations.map((citation) => [citation.evidenceId, citation]));
  return (
    <ul className="stack">
      {evidence.map((item) => (
        <EvidenceItem
          key={item.id}
          dispute={dispute}
          evidence={item}
          citation={citationsById.get(item.id)}
          selected={selectedIds.includes(item.id)}
          onToggleSelected={onToggleSelected}
        />
      ))}
    </ul>
  );
}
