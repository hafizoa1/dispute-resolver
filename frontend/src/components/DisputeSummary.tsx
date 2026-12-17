import type { Dispute, DisputeReason } from '../api/types';
import { disputeLabel } from '../lib/dispute';
import { dateTime } from '../lib/format';

const REASON_LABELS: Record<DisputeReason, string> = {
  SERVICE_NOT_RECEIVED: 'Service not received',
  OTHER: 'Other',
};

function reasonLabel(reason: DisputeReason | null): string {
  if (!reason) {
    return 'not recorded';
  }
  return REASON_LABELS[reason];
}

// No countdown is ever derived: an unknown deadline sends the merchant to the notice.
function deadline(responseDueAt: string | null): string {
  if (!responseDueAt) {
    return 'unknown: check the original notice';
  }
  return dateTime(responseDueAt);
}

export function DisputeSummary({ dispute }: { dispute: Dispute }) {
  const {
    customerClaim, reasonCode, status, responseDueAt, transactionReference, rrn,
    originalTransactionDate,
  } = dispute;

  return (
    <section>
      <h1>{disputeLabel(dispute)}</h1>
      <dl>
        <dt>Customer claim</dt>
        <dd>{customerClaim ?? 'not recorded'}</dd>
        <dt>Reason</dt>
        <dd>{reasonLabel(reasonCode)}</dd>
        <dt>Status</dt>
        <dd>{status}</dd>
        <dt>Response deadline</dt>
        <dd>{deadline(responseDueAt)}</dd>
        <dt>Provider transaction reference</dt>
        <dd>{transactionReference ?? 'not in the notice'}</dd>
        <dt>RRN</dt>
        <dd>{rrn ?? 'not in the notice'}</dd>
        <dt>Original transaction date</dt>
        <dd>{originalTransactionDate ?? 'not in the notice'}</dd>
      </dl>
    </section>
  );
}
