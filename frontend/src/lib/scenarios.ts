import { api } from '../api/client';

// Preset test situations for the simulator. Each run creates fresh records through the
// same endpoints the real flow uses (till order, signed card payment, dispute notice)
// and returns the new dispute's ID. Nothing here talks to the merchant page directly.

export interface Scenario {
  id: string;
  title: string;
  setup: string;
  expect: string;
  run: () => Promise<string>;
}

const CURRENCY = 'NGN';
const CARD_PAYMENT = 2_000_000; // ₦20,000
const CASH_PAYMENT = 1_000_000; // ₦10,000

// Fresh references per run, so repeated runs never collide (e.g. a duplicate order number).
function newRunReferences() {
  const runId = crypto.randomUUID().slice(0, 8).toUpperCase();
  return {
    orderNumber: `SIM-${runId}`,
    cardReference: `SIM-CARD-${runId}`,
    disputeReference: `SIM-DISPUTE-${runId}`,
  };
}

async function createSplitSaleOrder(orderNumber: string, cardReference: string | null) {
  await api.createTillOrder({
    orderNumber,
    totalMinor: CARD_PAYMENT + CASH_PAYMENT,
    cardAmountMinor: CARD_PAYMENT,
    cashAmountMinor: CASH_PAYMENT,
    currency: CURRENCY,
    cardTransactionReference: cardReference,
    closedAt: new Date().toISOString(),
  });
}

async function createMealNotReceivedDispute(cardReference: string, disputeReference: string): Promise<string> {
  const { id } = await api.createDispute({
    transactionReference: cardReference,
    amountMinor: CARD_PAYMENT,
    currency: CURRENCY,
    description: `Simulated dispute notice ${disputeReference}`,
    providerDisputeReference: disputeReference,
    customerClaim: 'meal not received',
    reasonCode: 'SERVICE_NOT_RECEIVED',
  });
  return id;
}

export const scenarios: Scenario[] = [
  {
    id: 'split-sale',
    title: 'Split sale',
    setup: 'Till order of ₦30,000 paid ₦20,000 by card and ₦10,000 in cash. The ₦20,000 card payment is disputed as "meal not received".',
    expect: 'The receipt is matched and its total still shows ₦30,000. Approval stays blocked until a selected evidence item declares the meal was provided.',
    run: async () => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences();
      await createSplitSaleOrder(orderNumber, cardReference);
      await api.sendDemoCardPayment({ transactionReference: cardReference, amount: CARD_PAYMENT });
      return createMealNotReceivedDispute(cardReference, disputeReference);
    },
  },
  {
    id: 'missing-match',
    title: 'Missing match',
    setup: 'Same sale and card payment, but the till never recorded which card payment it was.',
    expect: 'Till receipt shows "needs review" with the reason, and no receipt. Same amounts and date must not be used to guess.',
    run: async () => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences();
      await createSplitSaleOrder(orderNumber, null);
      await api.sendDemoCardPayment({ transactionReference: cardReference, amount: CARD_PAYMENT });
      return createMealNotReceivedDispute(cardReference, disputeReference);
    },
  },
  {
    id: 'ambiguous-match',
    title: 'Ambiguous match',
    setup: 'Two till orders both recorded the same card payment.',
    expect: 'Till receipt shows "needs review" naming both orders, and no receipt.',
    run: async () => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences();
      await createSplitSaleOrder(`${orderNumber}-A`, cardReference);
      await createSplitSaleOrder(`${orderNumber}-B`, cardReference);
      await api.sendDemoCardPayment({ transactionReference: cardReference, amount: CARD_PAYMENT });
      return createMealNotReceivedDispute(cardReference, disputeReference);
    },
  },
  {
    id: 'manual-upload',
    title: 'DR-01 manual upload',
    setup: 'A dispute with no structured reason and no till records. You upload the bill yourself on the case page.',
    expect: 'Upload a bill, save a defence and preview. Edit the defence in a second tab, then approve in the first: 409. Preview again and approve, then edit the case and check the approved snapshot hasn\'t changed.',
    run: async () => {
      const { cardReference, disputeReference } = newRunReferences();
      const { id } = await api.createDispute({
        transactionReference: cardReference,
        amountMinor: CARD_PAYMENT,
        currency: CURRENCY,
        description: `Simulated manual-upload dispute ${disputeReference}`,
        providerDisputeReference: disputeReference,
      });
      return id;
    },
  },
];
