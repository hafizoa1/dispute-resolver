import type { TillOrder, TillReceiptLookup } from '../api/types';
import { dateTime, money } from '../lib/format';

// Never shows a receipt unless the backend matched it. When it couldn't, the reason is
// shown instead - there is no "closest guess".
export function TillReceiptCard({ lookup }: { lookup: TillReceiptLookup }) {
  const { status, reason, receipt } = lookup;

  if (status !== 'MATCHED' || !receipt) {
    return (
      <div className="card" data-tone="warning">
        <h3>Till receipt: needs review</h3>
        <p>{reason}</p>
        <p className="hint">No receipt is shown because it couldn't be matched reliably.</p>
      </div>
    );
  }
  return <MatchedReceipt receipt={receipt} />;
}

function MatchedReceipt({ receipt }: { receipt: TillOrder }) {
  const {
    orderNumber, totalMinor, cardAmountMinor, cashAmountMinor, currency, cardTransactionReference, closedAt,
  } = receipt;

  return (
    <div className="card">
      <h3>Till receipt: matched</h3>
      <dl>
        <dt>Order</dt>
        <dd>{orderNumber}</dd>
        <dt>Receipt total</dt>
        <dd>{money(totalMinor, currency)}</dd>
        <dt>Paid by card</dt>
        <dd>{money(cardAmountMinor, currency)}, ref {cardTransactionReference}</dd>
        <dt>Paid in cash</dt>
        <dd>{money(cashAmountMinor, currency)}</dd>
        <dt>Closed</dt>
        <dd>{dateTime(closedAt)}</dd>
      </dl>
      <p className="hint">
        Matched by the card reference the till recorded. The receipt total covers the whole order, not
        just the disputed card payment.
      </p>
    </div>
  );
}
