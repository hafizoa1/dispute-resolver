// Mirrors the backend's response DTOs (backend/src/main/java/.../dto). Kept in one file
// so an API change breaks loudly here rather than silently across screens.

export type DisputeStatus = 'OPEN' | 'RESOLVED';
export type DisputeReason = 'SERVICE_NOT_RECEIVED' | 'OTHER';

export interface Dispute {
  id: string;
  transactionReference: string;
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
}

// amountRaw is the provider's raw figure - its unit/currency is NOT confirmed.
export interface PaymentEvent {
  id: string;
  webhookId: string;
  merchantReference: string | null;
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
  closedAt: string | null;
}

export interface TillReceiptLookup {
  status: 'MATCHED' | 'NEEDS_REVIEW';
  reason: string | null;
  cardTransactionReference: string;
  disputedCardAmountMinor: number;
  disputedCurrency: string;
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
  transactionReference: string;
  amountMinor: number;
  currency: string;
  description: string;
  providerDisputeReference?: string;
  customerClaim?: string;
  reasonCode?: DisputeReason;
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
  cardTransactionReference: string | null;
  closedAt: string;
}

export interface DemoCardPaymentInput {
  transactionReference: string;
  amount: number;
  transactionStatus?: string;
}

// Spring's ProblemDetail error body, plus the extra properties this API adds.
export interface Problem {
  status: number;
  title?: string;
  detail?: string;
  errors?: Record<string, string>;
  blockers?: string[];
}
