import { useParams } from 'react-router-dom';
import { useApproval } from '../api/queries';
import type { DefenceApproval } from '../api/types';
import { Breadcrumbs } from '../components/Breadcrumbs';
import { AttachmentPreview } from '../components/AttachmentPreview';
import { LoadError } from '../components/LoadError';
import { TillReceiptCard } from '../components/TillReceiptCard';
import { disputeLabel } from '../lib/dispute';
import { dateTime } from '../lib/format';
import { NotFoundPage } from './NotFoundPage';

export function ApprovalPage() {
  const { disputeId, approvalId } = useParams();
  if (!disputeId || !approvalId) {
    return <NotFoundPage />;
  }
  return <ApprovalLoader disputeId={disputeId} approvalId={approvalId} />;
}

function ApprovalLoader({ disputeId, approvalId }: { disputeId: string; approvalId: string }) {
  const { data: approval, error } = useApproval(disputeId, approvalId);

  if (error) {
    return <LoadError error={error} notFoundMessage="We couldn't find that approval" />;
  }
  if (!approval) {
    return <p>Loading approval…</p>;
  }
  return <ApprovalView disputeId={disputeId} approval={approval} />;
}

// Shows only what the server stored at approval time. Later edits to the case cannot
// change anything on this page.
function ApprovalView({ disputeId, approval }: { disputeId: string; approval: DefenceApproval }) {
  const { id, approvedAt, fingerprint, snapshot } = approval;
  const { dispute, tillReceipt, evidence, scopeDisclaimer } = snapshot;

  return (
    <section className="stack">
      <Breadcrumbs
        crumbs={[
          { label: 'Disputes', to: '/' },
          { label: disputeLabel(dispute), to: `/disputes/${disputeId}` },
          { label: 'Approved defence' },
        ]}
      />
      <h1>Approved defence</h1>
      <p className="warning" role="status">
        <strong>Approved locally. Not submitted.</strong> This app doesn't send defences anywhere; submit it
        through your provider's dispute process.
      </p>
      <p className="hint">This is a frozen snapshot. Later edits to the case don't change it.</p>
      <dl>
        <dt>Approved</dt>
        <dd>{dateTime(approvedAt)}</dd>
        <dt>Approval ID</dt>
        <dd>{id}</dd>
        <dt>Fingerprint</dt>
        <dd><code>{fingerprint}</code></dd>
      </dl>
      <h2>Defence text</h2>
      <blockquote>{dispute.defenceText}</blockquote>
      <TillReceiptCard lookup={tillReceipt} />
      <h2>Evidence ({evidence.length})</h2>
      <ul className="stack">
        {evidence.map((item) => (
          <AttachmentPreview key={item.evidenceId} disputeId={disputeId} item={item} />
        ))}
      </ul>
      <p className="hint">{scopeDisclaimer}</p>
    </section>
  );
}
