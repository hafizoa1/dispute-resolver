import { Link } from 'react-router-dom';
import type { Dispute } from '../api/types';
import { dateTime, money } from '../lib/format';

export function DisputeTable({ disputes }: { disputes: Dispute[] }) {
  return (
    <div className="table-scroll">
      <table>
        <thead>
          <tr>
            <th scope="col">Dispute</th>
            <th scope="col">Customer claim</th>
            <th scope="col">Disputed amount</th>
            <th scope="col">Response deadline</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {disputes.map((dispute) => (
            <DisputeRow key={dispute.id} dispute={dispute} />
          ))}
        </tbody>
      </table>
    </div>
  );
}

function DisputeRow({ dispute }: { dispute: Dispute }) {
  const {
    id, providerDisputeReference, transactionReference, customerClaim, amountMinor, currency, responseDueAt, status,
  } = dispute;

  return (
    <tr>
      <td>
        <Link to={`/disputes/${id}`}>{providerDisputeReference ?? transactionReference ?? id}</Link>
      </td>
      <td>{customerClaim ?? 'not recorded'}</td>
      <td>{money(amountMinor, currency)}</td>
      <td>{dateTime(responseDueAt)}</td>
      <td>{status}</td>
    </tr>
  );
}
