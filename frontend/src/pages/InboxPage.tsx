import { Link, useSearchParams } from 'react-router-dom';
import { useDisputes } from '../api/queries';
import type { Dispute, DisputeStatus } from '../api/types';
import { DisputeTable } from '../components/DisputeTable';
import { ErrorMessage } from '../components/ErrorMessage';

const FILTERS: { label: string; status: DisputeStatus | null }[] = [
  { label: 'All', status: null },
  { label: 'Open', status: 'OPEN' },
  { label: 'Resolved', status: 'RESOLVED' },
];

// Anything other than a known status in the URL means "all".
function parseStatus(value: string | null): DisputeStatus | null {
  if (value === 'OPEN' || value === 'RESOLVED') {
    return value;
  }
  return null;
}

// The merchant's disputes, newest first. The filter lives in the URL (?status=OPEN) so
// it survives reloads, back/forward and shared links.
export function InboxPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const status = parseStatus(searchParams.get('status'));
  const { data: disputes, error } = useDisputes(status);

  function selectFilter(next: DisputeStatus | null) {
    if (next) {
      setSearchParams({ status: next });
      return;
    }
    setSearchParams({});
  }

  return (
    <section className="stack">
      <h1>Disputes</h1>
      <div className="row" role="group" aria-label="Filter by status">
        {FILTERS.map(({ label, status: filterStatus }) => (
          <button
            key={label}
            type="button"
            aria-pressed={status === filterStatus}
            onClick={() => selectFilter(filterStatus)}
          >
            {label}
          </button>
        ))}
      </div>
      <InboxContent disputes={disputes} error={error} />
    </section>
  );
}

function InboxContent({ disputes, error }: { disputes: Dispute[] | undefined; error: Error | null }) {
  if (error) {
    return <ErrorMessage error={error} />;
  }
  if (!disputes) {
    return <p>Loading disputes…</p>;
  }
  if (disputes.length === 0) {
    return (
      <p>
        No disputes here yet. In demo mode, the <Link to="/simulator">simulator</Link> can create some.
      </p>
    );
  }
  return <DisputeTable disputes={disputes} />;
}
