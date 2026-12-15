import { useId, useState, type FormEvent } from 'react';
import { useUploadEvidence } from '../api/queries';
import { ErrorMessage } from './ErrorMessage';

export function UploadEvidenceForm({ disputeId }: { disputeId: string }) {
  const uploadEvidence = useUploadEvidence(disputeId);
  const { isPending, error } = uploadEvidence;
  const [file, setFile] = useState<File | null>(null);
  const [description, setDescription] = useState('');
  // File inputs can't be cleared through React state, so the form is remounted instead.
  const [formKey, setFormKey] = useState(0);
  const fileId = useId();
  const descriptionId = useId();

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!file) {
      return;
    }
    uploadEvidence.mutate({ file, description }, {
      onSuccess: () => {
        setFile(null);
        setDescription('');
        setFormKey((key) => key + 1);
      },
    });
  }

  return (
    <form key={formKey} className="stack card" onSubmit={handleSubmit}>
      <h3>Upload evidence</h3>
      <label htmlFor={fileId}>File (max 10 MB)</label>
      <input id={fileId} type="file" onChange={(event) => setFile(event.target.files?.[0] ?? null)} />
      <label htmlFor={descriptionId}>Description (optional)</label>
      <input id={descriptionId} value={description} onChange={(event) => setDescription(event.target.value)} />
      {error && <ErrorMessage error={error} />}
      <div>
        <button type="submit" disabled={!file || isPending}>Upload</button>
      </div>
    </form>
  );
}
