import { useId, type FormEvent } from 'react';
import { useSaveDefence } from '../api/queries';
import type { DefenceDraftControls } from '../lib/useDefenceDraft';
import { ErrorMessage } from './ErrorMessage';

interface DefenceEditorProps {
  disputeId: string;
  defence: DefenceDraftControls;
}

// The draft state lives in the parent (useDefenceDraft): unsaved text marks the preview
// out of date, and it has to be reconciled when newer saved text arrives from the server.
export function DefenceEditor({ disputeId, defence }: DefenceEditorProps) {
  const { draft, baseText, dirty, conflict, canSave, setDraft, markSaving, discardChanges } = defence;
  const saveDefence = useSaveDefence(disputeId);
  const { isPending, error } = saveDefence;
  const textareaId = useId();

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    markSaving(draft);
    saveDefence.mutate({ defenceText: draft, expectedDefenceText: baseText });
  }

  return (
    <section>
      <h2>Your defence</h2>
      {conflict && <NewerVersionNotice defence={defence} />}
      <form className="stack" onSubmit={handleSubmit}>
        <label htmlFor={textareaId}>Defence text</label>
        <textarea id={textareaId} rows={6} value={draft} onChange={(event) => setDraft(event.target.value)} />
        {error && <ErrorMessage error={error} />}
        <div className="row">
          <button type="submit" disabled={!canSave || isPending}>Save defence</button>
          {dirty && !conflict && (
            <button type="button" onClick={discardChanges}>Discard changes</button>
          )}
          <SaveStatus dirty={dirty} conflict={conflict} pending={isPending} />
        </div>
      </form>
    </section>
  );
}

// Shown when the saved defence changed elsewhere (e.g. another tab) while this editor had
// unsaved edits. Nothing is overwritten until the merchant chooses.
function NewerVersionNotice({ defence }: { defence: DefenceDraftControls }) {
  const { newerServerText, takeNewerVersion, keepMyText } = defence;
  return (
    <div className="card stack" data-tone="warning" role="alert">
      <p>
        <strong>The saved defence was changed somewhere else</strong> (for example in another tab) while you were
        editing. Your text is kept below and hasn't been saved. Choose which version to continue with:
      </p>
      <p className="hint">Newer saved version:</p>
      <blockquote>{newerServerText}</blockquote>
      <div className="row">
        <button type="button" onClick={takeNewerVersion}>Use the newer saved version</button>
        <button type="button" onClick={keepMyText}>Keep my text</button>
      </div>
      <p className="hint">Keeping your text lets you save it over the newer version. Nothing is saved until you do.</p>
    </div>
  );
}

function SaveStatus({ dirty, conflict, pending }: { dirty: boolean; conflict: boolean; pending: boolean }) {
  if (pending) {
    return <span>Saving…</span>;
  }
  if (conflict) {
    return <span className="warning">Choose a version above before saving</span>;
  }
  if (dirty) {
    return <span className="warning">Unsaved changes</span>;
  }
  return <span className="hint">Saved</span>;
}
