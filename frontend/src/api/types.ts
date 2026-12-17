// Mirrors the backend's response DTOs (backend/src/main/java/.../dto). Kept in one file
// so an API change breaks loudly here rather than silently across screens.

export type DisputeStatus = 'OPEN' | 'RESOLVED';
export type DisputeReason = 'SERVICE_NOT_RECEIVED' | 'OTHER';

// A notice identifies the card payment by the provider's transactionReference, or (DR-03B,
// synthetic format) by RRN + original transaction date. Either can be absent.
export interface Dispute {
  id: string;
  transactionReference: string | null;
  amountMinor: number;
  currency: string;
  description: string;
  status: DisputeStatus;
  createdAt: string;
  updatedAt: string;
  providerDisputeReference: string | null;
  customerClaim: string | null;
  responseDueAt: string | null;
  defenceText: string | null;
  reasonCode: DisputeReason | null;
  // Text, never a number: leading zeros are significant.
  rrn: string | null;
  originalTransactionDate: string | null;
  // M05B: a later notice with this provider case ID had different details. The case was
  // flagged, not overwritten. Null when no such notice arrived.
  noticeConflict: string | null;
  noticeConflictAt: string | null;
}

// amountRaw is the provider's raw figure - its unit/currency is NOT confirmed.
// merchantReference is the card payment attempt (PAY-...) the till sent at checkout.
export interface PaymentEvent {
  id: string;
  webhookId: string;
  transactionReference: string | null;
  merchantReference: string | null;
  rrn: string | null;
  transactionDate: string | null;
  amountRaw: number;
  transactionStatus: string | null;
  responseCode: string | null;
  receivedAt: string;
}

export interface TillOrder {
  id: string;
  orderNumber: string;
  totalMinor: number;
  cardAmountMinor: number;
  cashAmountMinor: number;
  currency: string;
  cardTransactionReference: string | null;
  // The card payment attempt recorded at checkout (DR-03B).
  cardPaymentReference: string | null;
  closedAt: string | null;
}

// TRANSACTION_REFERENCE: provider reference -> till order that recorded it (DR-03).
// RRN_AND_DATE: RRN + date -> the payment's attempt reference -> till order (DR-03B).
export type MatchMethod = 'TRANSACTION_REFERENCE' | 'RRN_AND_DATE';

export interface TillReceiptLookup {
  status: 'MATCHED' | 'NEEDS_REVIEW';
  matchMethod: MatchMethod;
  reason: string | null;
  cardTransactionReference: string | null;
  disputedCardAmountMinor: number;
  disputedCurrency: string;
  matchedPayment: PaymentEvent | null;
  receipt: TillOrder | null;
}

export interface Evidence {
  id: string;
  disputeId: string;
  fileName: string;
  contentType: string | null;
  sizeBytes: number;
  description: string | null;
  uploadedAt: string;
  observationText: string | null;
  documentedTransactionReference: string | null;
  showsServiceDelivered: boolean | null;
}

export interface CaseView {
  dispute: Dispute;
  paymentEvents: PaymentEvent[];
  paymentEventConflict: boolean;
  tillReceipt: TillReceiptLookup;
  evidence: Evidence[];
}

export interface EvidenceCitation {
  evidenceId: string;
  fileName: string;
  observationText: string | null;
  documentedTransactionReference: string | null;
  referenceMatches: boolean | null;
  showsServiceDelivered: boolean | null;
}

export interface ReviewGap {
  message: string;
  evidenceId: string | null;
}

export interface Review {
  dispute: Dispute;
  paymentEvents: PaymentEvent[];
  paymentEventConflict: boolean;
  tillReceipt: TillReceiptLookup;
  evidenceCitations: EvidenceCitation[];
  gaps: ReviewGap[];
  scopeDisclaimer: string;
  draftText: string;
}

export interface EvidencePreviewItem {
  evidenceId: string;
  fileName: string;
  observationText: string | null;
  documentedTransactionReference: string | null;
  referenceMatches: boolean | null;
  showsServiceDelivered: boolean | null;
  attachmentContent: string;
}

export interface DefencePreview {
  disputeId: string;
  dispute: Dispute;
  tillReceipt: TillReceiptLookup;
  evidence: EvidencePreviewItem[];
  warnings: ReviewGap[];
  approvalBlockers: string[];
  scopeDisclaimer: string;
  fingerprint: string;
}

export interface DefenceApproval {
  id: string;
  disputeId: string;
  fingerprint: string;
  approvedAt: string;
  snapshot: DefencePreview;
}

// ---- Requests ----------------------------------------------------------------------

export interface CreateDisputeInput {
  transactionReference?: string;
  amountMinor: number;
  currency: string;
  description: string;
  providerDisputeReference?: string;
  customerClaim?: string;
  reasonCode?: DisputeReason;
  rrn?: string;
  originalTransactionDate?: string;
}

// ---- Demo profile only (simulator) ------------------------------------------------

export interface DemoStatus {
  demoMode: boolean;
  businessId: string;
}

export interface CreateTillOrderInput {
  orderNumber: string;
  totalMinor: number;
  cardAmountMinor: number;
  cashAmountMinor: number;
  currency: string;
  cardTransactionReference?: string | null;
  cardPaymentReference?: string | null;
  closedAt: string;
}

export interface DemoCardPaymentInput {
  transactionReference: string;
  amount: number;
  transactionStatus?: string;
  merchantReference?: string | null;
  rrn?: string;
  transactionDate?: string;
}

// Spring's ProblemDetail error body, plus the extra properties this API adds.
export interface Problem {
  status: number;
  title?: string;
  detail?: string;
  errors?: Record<string, string>;
  blockers?: string[];
}
