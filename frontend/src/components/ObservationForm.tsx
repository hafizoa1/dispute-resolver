import { useId, useState, type FormEvent } from 'react';
import { useSaveObservation } from '../api/queries';
import type { Dispute, Evidence } from '../api/types';
import { paymentReference } from '../lib/dispute';
import { ErrorMessage } from './ErrorMessage';

interface ObservationFormProps {
  dispute: Dispute;
  evidence: Evidence;
  onDone: () => void;
}

export function ObservationForm({ dispute, evidence, onDone }: ObservationFormProps) {
  const { id: disputeId } = dispute;
  const {
    id: evidenceId,
    observationText: savedText,
    documentedTransactionReference,
    showsServiceDelivered: savedDeclaration,
  } = evidence;

  const saveObservation = useSaveObservation(disputeId);
  const [observationText, setObservationText] = useState(savedText ?? '');
  const [reference, setReference] = useState(documentedTransactionReference ?? paymentReference(dispute) ?? '');
  const [showsServiceDelivered, setShowsServiceDelivered] = useState(savedDeclaration === true);
  const textId = useId();
  const referenceId = useId();
  const declarationId = useId();

  const { isPending, error } = saveObservation;
  const canSave = observationText.trim() !== '' && reference.trim() !== '' && !isPending;

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    saveObservation.mutate(
      { evidenceId, observationText, documentedTransactionReference: reference, showsServiceDelivered },
      { onSuccess: onDone },
    );
  }

  return (
    <form className="stack" onSubmit={handleSubmit}>
      <label htmlFor={textId}>What does this record show?</label>
      <textarea
        id={textId}
        rows={3}
        value={observationText}
        onChange={(event) => setObservationText(event.target.value)}
      />

      <label htmlFor={referenceId}>Payment reference this record is for</label>
      <input id={referenceId} value={reference} onChange={(event) => setReference(event.target.value)} />

      <div className="row">
        <input
          id={declarationId}
          type="checkbox"
          checked={showsServiceDelivered}
          onChange={(event) => setShowsServiceDelivered(event.target.checked)}
        />
        <label htmlFor={declarationId}>I declare this record shows the meal or service was provided</label>
      </div>
      <p className="hint">This is your statement. The system doesn't read the file to check it.</p>

      {error && <ErrorMessage error={error} />}
      <div className="row">
        <button type="submit" disabled={!canSave}>Save observation</button>
        <button type="button" onClick={onDone}>Cancel</button>
      </div>
    </form>
  );
}
