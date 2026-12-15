import { useId, type FormEvent } from 'react';
import { useSaveDefence } from '../api/queries';
import { ErrorMessage } from './ErrorMessage';

interface DefenceEditorProps {
  disputeId: string;
  savedText: string;
  draft: string;
  onDraftChange: (text: string) => void;
}

// The draft lives in the parent: unsaved text must mark the preview out of date, and it
// must survive the case being reloaded after other edits.
export function DefenceEditor({ disputeId, savedText, draft, onDraftChange }: DefenceEditorProps) {
  const saveDefence = useSaveDefence(disputeId);
  const { isPending, error } = saveDefence;
  const textareaId = useId();
  const dirty = draft !== savedText;
  const canSave = dirty && draft.trim() !== '' && !isPending;

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    saveDefence.mutate(draft);
  }

  return (
    <section>
      <h2>Your defence</h2>
      <form className="stack" onSubmit={handleSubmit}>
        <label htmlFor={textareaId}>Defence text</label>
        <textarea id={textareaId} rows={6} value={draft} onChange={(event) => onDraftChange(event.target.value)} />
        {error && <ErrorMessage error={error} />}
        <div className="row">
          <button type="submit" disabled={!canSave}>Save defence</button>
          {dirty && (
            <button type="button" onClick={() => onDraftChange(savedText)}>Discard changes</button>
          )}
          <SaveStatus dirty={dirty} pending={isPending} />
        </div>
      </form>
    </section>
  );
}

function SaveStatus({ dirty, pending }: { dirty: boolean; pending: boolean }) {
  if (pending) {
    return <span>Saving…</span>;
  }
  if (dirty) {
    return <span className="warning">Unsaved changes</span>;
  }
  return <span className="hint">Saved</span>;
}
