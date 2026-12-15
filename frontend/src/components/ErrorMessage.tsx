import { ApiError } from '../api/client';

export function ErrorMessage({ error }: { error: Error }) {
  if (!(error instanceof ApiError)) {
    return <p role="alert" className="error">{error.message}</p>;
  }
  const fieldErrors = Object.entries(error.problem.errors ?? {});
  return (
    <div role="alert" className="error">
      <p>{error.message}</p>
      {fieldErrors.length > 0 && (
        <ul>
          {fieldErrors.map(([field, message]) => (
            <li key={field}>{field}: {message}</li>
          ))}
        </ul>
      )}
    </div>
  );
}
