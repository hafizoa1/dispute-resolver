import { useId, useState } from 'react';
import { api } from '../api/client';
import type { Dispute, Evidence, EvidenceCitation } from '../api/types';
import { ObservationForm } from './ObservationForm';

interface EvidenceItemProps {
  dispute: Dispute;
  evidence: Evidence;
  citation: EvidenceCitation | undefined;
  selected: boolean;
  onToggleSelected: (evidenceId: string) => void;
}

export function EvidenceItem({ dispute, evidence, citation, selected, onToggleSelected }: EvidenceItemProps) {
  const { id: evidenceId, fileName, description, observationText } = evidence;
  const referenceMatches = citation?.referenceMatches ?? null;
  const [editing, setEditing] = useState(false);
  const selectId = useId();

  return (
    <li className="card">
      <p>
        <a href={api.evidenceFileUrl(dispute.id, evidenceId)} target="_blank" rel="noreferrer">
          {fileName}
        </a>{' '}
        <span className="hint">{description}</span>
      </p>
      <ObservationSummary evidence={evidence} referenceMatches={referenceMatches} />

      <div className="row">
        <input id={selectId} type="checkbox" checked={selected} onChange={() => onToggleSelected(evidenceId)} />
        <label htmlFor={selectId}>Include in defence</label>
        {!editing && (
          <button type="button" onClick={() => setEditing(true)}>
            {observationButtonLabel(observationText)}
          </button>
        )}
      </div>

      {editing && <ObservationForm dispute={dispute} evidence={evidence} onDone={() => setEditing(false)} />}
    </li>
  );
}

function observationButtonLabel(observationText: string | null): string {
  if (observationText) {
    return 'Edit observation';
  }
  return 'Add observation';
}

function ObservationSummary({ evidence, referenceMatches }: {
  evidence: Evidence;
  referenceMatches: boolean | null;
}) {
  const { observationText, documentedTransactionReference, showsServiceDelivered } = evidence;

  if (!observationText) {
    return <p className="warning">No observation recorded yet.</p>;
  }
  return (
    <div>
      <p>“{observationText}”</p>
      <p className="hint">
        Reference {documentedTransactionReference}: <ReferenceMatch matches={referenceMatches} />
      </p>
      {showsServiceDelivered === true && (
        <p className="hint">You declared this record shows the service was provided (not checked by the system).</p>
      )}
    </div>
  );
}

function ReferenceMatch({ matches }: { matches: boolean | null }) {
  if (matches === true) {
    return <span className="ok">matches the dispute</span>;
  }
  if (matches === false) {
    return <span className="warning">does not match the dispute</span>;
  }
  return <span>not compared</span>;
}
