import type { Dispute } from '../api/types';

// Mirrors the backend's DisputeResponse.paymentReference(): the identifier the notice gave
// for the card payment - the provider transactionReference, otherwise the RRN. Evidence
// observations declare which payment they document by this value.
export function paymentReference(dispute: Dispute): string | null {
  const { transactionReference, rrn } = dispute;
  return transactionReference ?? rrn;
}

// How a dispute is named on screen: the provider's case ID, otherwise our own ID.
export function disputeLabel(dispute: Dispute): string {
  const { providerDisputeReference, id } = dispute;
  return `Dispute ${providerDisputeReference ?? id}`;
}
