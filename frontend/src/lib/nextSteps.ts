import type { Dispute, EvidenceCitation, MatchMethod, TillReceiptLookup } from '../api/types';
import { paymentReference } from './dispute';

// What the merchant should do next, worked out only from what the case already shows.
// It never suggests a receipt the backend didn't match, and never invents a deadline.
export interface NextStepsInput {
  dispute: Dispute;
  tillReceipt: TillReceiptLookup;
  citations: EvidenceCitation[];
  selectedIds: string[];
}

export function nextSteps({ dispute, tillReceipt, citations, selectedIds }: NextStepsInput): string[] {
  const steps = caseSteps(dispute, tillReceipt, citations, selectedIds);
  if (steps.length === 0) {
    steps.push('Write your defence, then preview and approve it.');
  }
  // A reminder, not a blocker: it never stops the case being ready.
  if (!dispute.responseDueAt) {
    steps.unshift('Deadline unknown: check the original notice for the response deadline.');
  }
  return steps;
}

function caseSteps(
  dispute: Dispute,
  tillReceipt: TillReceiptLookup,
  citations: EvidenceCitation[],
  selectedIds: string[],
): string[] {
  const steps: string[] = [];
  if (dispute.noticeConflict) {
    steps.push(`A later notice with this case ID had different details (${dispute.noticeConflict}). `
      + 'The case wasn’t changed. Check which details are right with your provider.');
  }
  if (tillReceipt.status !== 'MATCHED') {
    steps.push(unmatchedStep(tillReceipt));
  }
  if (dispute.reasonCode === 'SERVICE_NOT_RECEIVED') {
    const serviceStep = serviceRecordStep(dispute, tillReceipt, citations, selectedIds);
    if (serviceStep) {
      steps.push(serviceStep);
    }
  }
  return steps;
}

const WHAT_TO_CHECK: Record<MatchMethod, string> = {
  TRANSACTION_REFERENCE:
    'Check the provider transaction reference on the notice against the card reference your till recorded.',
  RRN_AND_DATE:
    'Check the RRN and original transaction date on the notice against your card payments, and that the '
    + 'till recorded the card payment at checkout.',
};

function unmatchedStep({ reason, matchMethod }: TillReceiptLookup): string {
  return `The dispute couldn't be linked to a till receipt: ${reason ?? 'no reason given'} `
    + WHAT_TO_CHECK[matchMethod];
}

// The same rule the server applies before approval: a selected record the merchant has
// declared shows the service was provided, for this dispute's payment.
function supportsService({ showsServiceDelivered, referenceMatches }: EvidenceCitation): boolean {
  return showsServiceDelivered === true && referenceMatches === true;
}

function serviceRecordStep(
  dispute: Dispute,
  tillReceipt: TillReceiptLookup,
  citations: EvidenceCitation[],
  selectedIds: string[],
): string | null {
  const supporting = citations.filter(supportsService);
  if (supporting.some(({ evidenceId }) => selectedIds.includes(evidenceId))) {
    return null;
  }
  const prefix = servicePrefix(tillReceipt);
  const unselected = supporting[0];
  if (unselected) {
    return `${prefix}${unselected.fileName}: You marked this record as evidence of service. Select it and preview.`;
  }
  return `${prefix}Upload a record that shows the service was provided, add an observation saying so for `
    + `${paymentReference(dispute) ?? 'this payment'}, and select it.`;
}

function servicePrefix({ status }: TillReceiptLookup): string {
  if (status === 'MATCHED') {
    return 'The receipt links the payment, but doesn’t show the meal was served. ';
  }
  return 'The customer says the service wasn’t received. ';
}
