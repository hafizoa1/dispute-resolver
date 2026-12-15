import type { CaseView, PaymentEvent } from '../api/types';
import { dateTime, money } from '../lib/format';
import { TillReceiptCard } from './TillReceiptCard';

// The disputed amount, the card payment and the till receipt are three separate records
// and are always shown separately - never added together or merged into one figure.
export function AmountsPanel({ caseView }: { caseView: CaseView }) {
  const { dispute, paymentEvents, paymentEventConflict, tillReceipt } = caseView;
  const { amountMinor, currency } = dispute;

  return (
    <section>
      <h2>Amounts and records</h2>
      <dl>
        <dt>Disputed card amount</dt>
        <dd>{money(amountMinor, currency)}</dd>
      </dl>
      <PaymentEvents events={paymentEvents} conflict={paymentEventConflict} />
      <TillReceiptCard lookup={tillReceipt} />
    </section>
  );
}

function PaymentEvents({ events, conflict }: { events: PaymentEvent[]; conflict: boolean }) {
  if (events.length === 0) {
    return (
      <div className="card" data-tone="warning">
        <h3>Card payment</h3>
        <p>No card payment is recorded for this payment reference.</p>
      </div>
    );
  }
  return (
    <div className="card">
      <h3>Card payment</h3>
      {conflict && (
        <p className="warning" role="status">
          These payment records disagree with each other, so the disputed payment can't be identified.
        </p>
      )}
      <ul>
        {events.map((event) => (
          <PaymentEventRow key={event.id} event={event} />
        ))}
      </ul>
    </div>
  );
}

function PaymentEventRow({ event }: { event: PaymentEvent }) {
  const { transactionStatus, amountRaw, receivedAt } = event;
  return (
    <li>
      {transactionStatus ?? 'status not recorded'}: raw provider amount {amountRaw}{' '}
      <span className="hint">(unit not confirmed), received {dateTime(receivedAt)}</span>
    </li>
  );
}
