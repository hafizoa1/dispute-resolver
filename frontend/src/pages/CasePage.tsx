import { useParams } from 'react-router-dom';
import { useCaseView, useReview } from '../api/queries';
import { CaseWorkspace } from '../components/CaseWorkspace';
import { LoadError } from '../components/LoadError';
import { NotFoundPage } from './NotFoundPage';

export function CasePage() {
  const { disputeId } = useParams();
  if (!disputeId) {
    return <NotFoundPage />;
  }
  // Keyed so switching disputes starts with fresh draft/selection/preview state.
  return <CaseLoader key={disputeId} disputeId={disputeId} />;
}

function CaseLoader({ disputeId }: { disputeId: string }) {
  const { data: caseView, error: caseError } = useCaseView(disputeId);
  const { data: review, error: reviewError } = useReview(disputeId);

  if (caseError) {
    return <LoadError error={caseError} notFoundMessage="We couldn't find that dispute" />;
  }
  if (reviewError) {
    return <LoadError error={reviewError} notFoundMessage="We couldn't find that dispute" />;
  }
  if (!caseView || !review) {
    return <p>Loading case…</p>;
  }
  return <CaseWorkspace caseView={caseView} review={review} />;
}
