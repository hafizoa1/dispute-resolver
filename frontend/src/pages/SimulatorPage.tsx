import { useSearchParams } from 'react-router-dom';
import { hasStatus } from '../api/client';
import { useDemoStatus } from '../api/queries';
import { ErrorMessage } from '../components/ErrorMessage';
import { ScenarioCard } from '../components/ScenarioCard';
import { scenarios } from '../lib/scenarios';

// Plays the outside world (till, card provider, dispute notice) to set up test cases.
// Only works when the backend confirms demo mode; the seed endpoints don't exist otherwise.
// Browser test runs open /simulator?runLabel=E2ERUN<timestamp> so everything they create
// can be removed afterwards. Anything else in the URL is ignored.
function parseRunLabel(value: string | null): string | null {
  if (value && /^E2ERUN\d{14}$/.test(value)) {
    return value;
  }
  return null;
}

export function SimulatorPage() {
  const { data: status, error } = useDemoStatus();
  const [searchParams] = useSearchParams();
  const runLabel = parseRunLabel(searchParams.get('runLabel'));

  if (hasStatus(error, 404)) {
    return <DemoModeOff />;
  }
  if (error) {
    return <ErrorMessage error={error} />;
  }
  if (!status) {
    return <p>Checking demo mode…</p>;
  }

  return (
    <section className="stack">
      <h1>Simulator</h1>
      <p className="hint">
        Demo mode. Each run creates synthetic records for business {status.businessId} with fresh references.
      </p>
      {runLabel && <p className="hint">Test run {runLabel}: its records are removed when the run ends.</p>}
      <ul className="stack">
        {scenarios.map((scenario) => (
          <ScenarioCard key={scenario.id} scenario={scenario} runLabel={runLabel} />
        ))}
      </ul>
    </section>
  );
}

function DemoModeOff() {
  return (
    <section className="stack">
      <h1>Simulator</h1>
      <p className="warning">Demo mode is off, so the simulator is disabled.</p>
      <p>Start the demo database and the backend with the demo profile, from the repo root:</p>
      <pre className="draft">
        {'docker compose -f compose.demo.yml up -d --wait\n(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo)'}
      </pre>
    </section>
  );
}
