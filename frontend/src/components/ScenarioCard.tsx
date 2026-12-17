import { Link } from 'react-router-dom';
import { useRunScenario } from '../api/queries';
import type { Scenario } from '../lib/scenarios';
import { ErrorMessage } from './ErrorMessage';

export function ScenarioCard({ scenario, runLabel }: { scenario: Scenario; runLabel: string | null }) {
  const { title, setup, expect } = scenario;
  const runScenario = useRunScenario();
  const { data: disputeId, error, isPending } = runScenario;

  return (
    <li className="card stack">
      <h2>{title}</h2>
      <p>{setup}</p>
      <p className="hint">Expect: {expect}</p>
      <div className="row">
        <button type="button" onClick={() => runScenario.mutate({ scenario, runLabel })} disabled={isPending}>
          Run scenario
        </button>
        {isPending && <span>Creating records…</span>}
      </div>
      {error && <ErrorMessage error={error} />}
      {disputeId && (
        <p className="ok">
          Created dispute {disputeId}. <Link to={`/disputes/${disputeId}`}>Open merchant case</Link>
        </p>
      )}
    </li>
  );
}
