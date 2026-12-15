import { Link } from 'react-router-dom';
import { hasStatus } from '../api/client';
import { ErrorMessage } from './ErrorMessage';

// For pages reached by a link: a 404 (unknown or malformed ID) is a normal outcome, so
// it gets a plain explanation and a way back instead of the raw error.
export function LoadError({ error, notFoundMessage }: { error: Error; notFoundMessage: string }) {
  if (hasStatus(error, 404)) {
    return (
      <section className="stack">
        <h1>{notFoundMessage}</h1>
        <p>The link may be wrong or out of date.</p>
        <p><Link to="/">Back to your disputes</Link></p>
      </section>
    );
  }
  return <ErrorMessage error={error} />;
}
