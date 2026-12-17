import { describe, expect, it } from 'vitest';
import type { Dispute, EvidenceCitation, TillReceiptLookup } from '../api/types';
import { nextSteps, type NextStepsInput } from './nextSteps';

const dispute: Dispute = {
  id: 'd1',
  transactionReference: null,
  amountMinor: 2_000_000,
  currency: 'NGN',
  description: 'notice',
  status: 'OPEN',
  createdAt: '2026-12-17T10:00:00Z',
  updatedAt: '2026-12-17T10:00:00Z',
  providerDisputeReference: 'DSP-1',
  customerClaim: 'meal not received',
  responseDueAt: '2026-12-30T10:00:00Z',
  defenceText: null,
  reasonCode: 'SERVICE_NOT_RECEIVED',
  rrn: '000000123456',
  originalTransactionDate: '2026-12-16',
  noticeConflict: null,
  noticeConflictAt: null,
};

const matched: TillReceiptLookup = {
  status: 'MATCHED',
  matchMethod: 'RRN_AND_DATE',
  reason: null,
  cardTransactionReference: null,
  disputedCardAmountMinor: 2_000_000,
  disputedCurrency: 'NGN',
  matchedPayment: null,
  receipt: null,
};

const ambiguous: TillReceiptLookup = {
  ...matched,
  status: 'NEEDS_REVIEW',
  reason: '2 approved card payments share this RRN and date.',
};

function citation(evidenceId: string, overrides: Partial<EvidenceCitation> = {}): EvidenceCitation {
  return {
    evidenceId,
    fileName: `${evidenceId}.txt`,
    observationText: 'Kitchen ticket for the order.',
    documentedTransactionReference: '000000123456',
    referenceMatches: true,
    showsServiceDelivered: true,
    ...overrides,
  };
}

function input(overrides: Partial<NextStepsInput> = {}): NextStepsInput {
  return { dispute, tillReceipt: matched, citations: [], selectedIds: [], ...overrides };
}

describe('nextSteps', () => {
  it('says what could not be linked and what to check, without suggesting a receipt', () => {
    const [step] = nextSteps(input({ tillReceipt: ambiguous, dispute: { ...dispute, reasonCode: 'OTHER' } }));
    expect(step).toContain('couldn\'t be linked');
    expect(step).toContain('2 approved card payments share this RRN and date.');
    expect(step).toContain('Check the RRN and original transaction date');
    expect(step).not.toMatch(/receipt links/);
  });

  it('names the provider reference when the notice used one', () => {
    const lookup: TillReceiptLookup = { ...ambiguous, matchMethod: 'TRANSACTION_REFERENCE' };
    const [step] = nextSteps(input({ tillReceipt: lookup, dispute: { ...dispute, reasonCode: 'OTHER' } }));
    expect(step).toContain('provider transaction reference');
  });

  it('says a matched receipt does not show the meal was served, and asks for a record', () => {
    const [step] = nextSteps(input());
    expect(step).toContain('The receipt links the payment, but doesn’t show the meal was served.');
    expect(step).toContain('Upload a record');
    expect(step).toContain('000000123456');
  });

  it('points at an attached but unselected record instead of asking for an upload', () => {
    const [step] = nextSteps(input({ citations: [citation('kitchen-ticket')] }));
    expect(step).toContain('kitchen-ticket.txt: You marked this record as evidence of service. Select it and preview.');
    expect(step).toContain('Select it and preview.');
    expect(step).not.toContain('Upload');
  });

  it('ignores records that do not support the service or document another payment', () => {
    const citations = [
      citation('bill', { showsServiceDelivered: false }),
      citation('other-sale', { referenceMatches: false }),
    ];
    const [step] = nextSteps(input({ citations }));
    expect(step).toContain('Upload a record');
  });

  it('is ready to preview once a supporting record is selected', () => {
    const steps = nextSteps(input({ citations: [citation('kitchen-ticket')], selectedIds: ['kitchen-ticket'] }));
    expect(steps).toEqual(['Write your defence, then preview and approve it.']);
  });

  it('does not ask for a service record on other dispute reasons', () => {
    const steps = nextSteps(input({ dispute: { ...dispute, reasonCode: 'OTHER' } }));
    expect(steps).toEqual(['Write your defence, then preview and approve it.']);
  });

  it('says to check the original notice when the deadline is unknown, with no countdown', () => {
    const steps = nextSteps(input({ dispute: { ...dispute, responseDueAt: null, reasonCode: 'OTHER' } }));
    expect(steps).toEqual([
      'Deadline unknown: check the original notice for the response deadline.',
      'Write your defence, then preview and approve it.',
    ]);
  });

  it('flags a later notice with different details instead of saying the case is ready', () => {
    const flagged = { ...dispute, reasonCode: 'OTHER' as const, noticeConflict: 'amountMinor: case has 2000000, this notice has 2500000' };
    const steps = nextSteps(input({ dispute: flagged }));
    expect(steps).toHaveLength(1);
    expect(steps[0]).toContain('A later notice with this case ID had different details (amountMinor');
    expect(steps[0]).toContain('The case wasn’t changed.');
  });
});
