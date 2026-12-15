import { useId, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';

// No inbox yet: open a case by its ID (from POST /api/disputes, or the simulator later).
export function HomePage() {
  const navigate = useNavigate();
  const [disputeId, setDisputeId] = useState('');
  const inputId = useId();
  const trimmedId = disputeId.trim();

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (trimmedId) {
      navigate(`/disputes/${encodeURIComponent(trimmedId)}`);
    }
  }

  return (
    <section>
      <h1>Open a dispute</h1>
      <form className="stack" onSubmit={handleSubmit}>
        <label htmlFor={inputId}>Dispute ID</label>
        <input id={inputId} value={disputeId} onChange={(event) => setDisputeId(event.target.value)} />
        <div>
          <button type="submit" disabled={!trimmedId}>Open case</button>
        </div>
      </form>
    </section>
  );
}
