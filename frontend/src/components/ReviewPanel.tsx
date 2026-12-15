import type { Review, ReviewGap } from '../api/types';

export function ReviewPanel({ review }: { review: Review }) {
  const { evidenceCitations, scopeDisclaimer, gaps, draftText } = review;
  const fileNames = new Map(evidenceCitations.map(({ evidenceId, fileName }) => [evidenceId, fileName]));

  return (
    <section>
      <h2>Review</h2>
      <p className="hint">{scopeDisclaimer}</p>
      <GapList gaps={gaps} fileNames={fileNames} />
      <details>
        <summary>Draft text</summary>
        <pre className="draft">{draftText}</pre>
      </details>
    </section>
  );
}

function GapList({ gaps, fileNames }: { gaps: ReviewGap[]; fileNames: Map<string, string> }) {
  if (gaps.length === 0) {
    return <p>No gaps found.</p>;
  }
  return (
    <ul className="warning">
      {gaps.map(({ message, evidenceId }, index) => (
        <li key={`${evidenceId ?? 'case'}-${index}`}>
          {message}
          {evidenceId && <span className="hint"> ({fileNames.get(evidenceId)})</span>}
        </li>
      ))}
    </ul>
  );
}
