import type { Dispute } from '../api/types';

// Mirrors the backend's DisputeResponse.paymentReference(): the identifier the notice gave
// for the card payment - the provider transactionReference, otherwise the RRN. Evidence
// observations declare which payment they document by this value.
export function paymentReference(dispute: Dispute): string | null {
  const { transactionReference, rrn } = dispute;
  return transactionReference ?? rrn;
}
