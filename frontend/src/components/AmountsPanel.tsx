import type { CaseView, PaymentEvent } from '../api/types';
import { dateTime, money } from '../lib/format';
import { TillReceiptCard } from './TillReceiptCard';

// The disputed amount, the card payment and the till receipt are separate records and are
// always shown separately - never added together or merged into one figure.
export function AmountsPanel({ caseView }: { caseView: CaseView }) {
  const { dispute, paymentEvents, paymentEventConflict, tillReceipt } = caseView;
  const { amountMinor, currency } = dispute;
  const { matchedPayment } = tillReceipt;

  return (
    <section>
      <h2>Amounts and records</h2>
      <dl>
        <dt>Disputed card amount</dt>
        <dd>{money(amountMinor, currency)}</dd>
      </dl>
      {matchedPayment && <MatchedPayment payment={matchedPayment} />}
      <PaymentEvents events={paymentEvents} conflict={paymentEventConflict} />
      <TillReceiptCard lookup={tillReceipt} />
    </section>
  );
}

// The one approved card payment the receipt was reached through.
function MatchedPayment({ payment }: { payment: PaymentEvent }) {
  const { transactionReference, merchantReference, rrn, transactionDate, transactionStatus, amountRaw } = payment;
  return (
    <div className="card">
      <h3>Matched card payment</h3>
      <dl>
        <dt>Provider reference</dt>
        <dd>{transactionReference ?? 'not recorded'}</dd>
        <dt>Card payment attempt</dt>
        <dd>{merchantReference ?? 'not recorded'}</dd>
        <dt>RRN</dt>
        <dd>{rrn ?? 'not recorded'}</dd>
        <dt>Transaction date</dt>
        <dd>{transactionDate ?? 'not recorded'}</dd>
        <dt>Status</dt>
        <dd>{transactionStatus ?? 'not recorded'}</dd>
        <dt>Provider amount</dt>
        <dd>{amountRaw} <span className="hint">(raw provider figure, unit not confirmed)</span></dd>
      </dl>
    </div>
  );
}

function PaymentEvents({ events, conflict }: { events: PaymentEvent[]; conflict: boolean }) {
  if (events.length === 0) {
    return (
      <div className="card" data-tone="warning">
        <h3>Card payment records</h3>
        <p>No card payment is recorded for the identifier in this notice.</p>
      </div>
    );
  }
  return (
    <details className="card">
      <summary>Card payment records found for this notice ({events.length})</summary>
      {conflict && (
        <p className="warning" role="status">
          These payment records disagree with each other.
        </p>
      )}
      <ul>
        {events.map((event) => (
          <PaymentEventRow key={event.id} event={event} />
        ))}
      </ul>
    </details>
  );
}

function PaymentEventRow({ event }: { event: PaymentEvent }) {
  const { transactionStatus, transactionReference, merchantReference, amountRaw, receivedAt } = event;
  return (
    <li>
      {transactionStatus ?? 'status not recorded'}: {transactionReference ?? 'no provider reference'}
      {merchantReference && <>, attempt {merchantReference}</>}, raw provider amount {amountRaw}{' '}
      <span className="hint">(unit not confirmed), received {dateTime(receivedAt)}</span>
    </li>
  );
}
