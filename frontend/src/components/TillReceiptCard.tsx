import type { MatchMethod, TillOrder, TillReceiptLookup } from '../api/types';
import { dateTime, money } from '../lib/format';

const MATCH_EXPLANATIONS: Record<MatchMethod, string> = {
  TRANSACTION_REFERENCE: 'Matched by the card reference the till recorded.',
  RRN_AND_DATE:
    'Matched by the notice’s RRN and transaction date to one approved card payment, then by the card payment '
    + 'attempt the till linked to this order at checkout.',
};

// Never shows a receipt unless the backend matched it. When it couldn't, the reason is
// shown instead - there is no "closest guess".
export function TillReceiptCard({ lookup }: { lookup: TillReceiptLookup }) {
  const { status, reason, receipt, matchMethod } = lookup;

  if (status !== 'MATCHED' || !receipt) {
    return (
      <div className="card" data-tone="warning">
        <h3>Till receipt: needs review</h3>
        <p>{reason}</p>
        <p className="hint">No receipt is attached because it couldn't be matched reliably.</p>
      </div>
    );
  }
  return <MatchedReceipt receipt={receipt} matchMethod={matchMethod} />;
}

// The card reference that actually linked this receipt to the payment.
function linkingCardReference(receipt: TillOrder, matchMethod: MatchMethod): string | null {
  if (matchMethod === 'RRN_AND_DATE') {
    return receipt.cardPaymentReference;
  }
  return receipt.cardTransactionReference;
}

function MatchedReceipt({ receipt, matchMethod }: { receipt: TillOrder; matchMethod: MatchMethod }) {
  const { orderNumber, totalMinor, cardAmountMinor, cashAmountMinor, currency, closedAt } = receipt;

  return (
    <div className="card">
      <h3>Till receipt: matched</h3>
      <dl>
        <dt>Order</dt>
        <dd>{orderNumber}</dd>
        <dt>Receipt total</dt>
        <dd>{money(totalMinor, currency)}</dd>
        <dt>Paid by card</dt>
        <dd>{money(cardAmountMinor, currency)}, ref {linkingCardReference(receipt, matchMethod)}</dd>
        <dt>Paid in cash</dt>
        <dd>{money(cashAmountMinor, currency)}</dd>
        <dt>Closed</dt>
        <dd>{dateTime(closedAt)}</dd>
      </dl>
      <p className="hint">
        {MATCH_EXPLANATIONS[matchMethod]} The receipt total covers the whole order, not just the disputed card
        payment.
      </p>
    </div>
  );
}
