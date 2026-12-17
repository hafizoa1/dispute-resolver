import { api, hasStatus } from '../api/client';

// Preset test situations for the simulator. Each run creates fresh records through the
// same endpoints the real flow uses (till order, signed card payment, dispute notice)
// and returns the new dispute's ID. Nothing here talks to the merchant page directly.

export interface Scenario {
  id: string;
  title: string;
  setup: string;
  expect: string;
  // runLabel is set only by browser test runs (see e2e/), so their records can be cleaned up.
  run: (runLabel: string | null) => Promise<string>;
}

const CURRENCY = 'NGN';
const CARD_PAYMENT = 2_000_000; // ₦20,000
const CASH_PAYMENT = 1_000_000; // ₦10,000

// A fresh ID per run, so repeated runs never collide (e.g. a duplicate order number). A
// browser test run's label goes in front, so every reference it creates carries it.
function newRunId(runLabel: string | null): string {
  const randomPart = crypto.randomUUID().slice(0, 8).toUpperCase();
  if (!runLabel) {
    return randomPart;
  }
  return `${runLabel}-${randomPart}`;
}

function newRunReferences(runLabel: string | null) {
  const runId = newRunId(runLabel);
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

async function createMealNotReceivedDispute(
  cardReference: string,
  disputeReference: string,
  amountMinor = CARD_PAYMENT,
): Promise<string> {
  const { id } = await api.createDispute({
    transactionReference: cardReference,
    amountMinor,
    currency: CURRENCY,
    description: `Simulated dispute notice ${disputeReference}`,
    providerDisputeReference: disputeReference,
    customerClaim: 'meal not received',
    reasonCode: 'SERVICE_NOT_RECEIVED',
  });
  return id;
}

// ---- DR-03B: RRN-based notice (synthetic format) ------------------------------------

// One restaurant sale's distinct identifiers, fresh per run.
interface RrnSale {
  orderNumber: string;       // till order, e.g. ORD-DEMO-1A2B3C4D
  paymentAttempt: string;    // card payment attempt / merchantReference, e.g. PAY-DEMO-…
  providerReference: string; // provider transactionReference, e.g. MP-DEMO-…
  rrn: string;               // 12 characters, text, leading zeros kept, e.g. 000000123456
  disputeId: string;         // provider dispute ID, e.g. DSP-DEMO-…
}

function newRrnSale(runLabel: string | null): RrnSale {
  const runId = newRunId(runLabel);
  const [random] = crypto.getRandomValues(new Uint32Array(1));
  return {
    orderNumber: `ORD-DEMO-${runId}`,
    paymentAttempt: `PAY-DEMO-${runId}`,
    providerReference: `MP-DEMO-${runId}`,
    rrn: `000000${String(random % 1_000_000).padStart(6, '0')}`,
    disputeId: `DSP-DEMO-${runId}`,
  };
}

// The original transaction date the notice and the payment both carry.
function today(): string {
  return new Date().toISOString().slice(0, 10);
}

// Checkout: ₦20,000 card + ₦10,000 cash. The card part records its payment attempt on the
// order (the link the lookup follows); pass null to simulate a till that didn't record it.
async function checkout(sale: RrnSale, linkedPaymentAttempt: string | null) {
  await api.createTillOrder({
    orderNumber: sale.orderNumber,
    totalMinor: CARD_PAYMENT + CASH_PAYMENT,
    cardAmountMinor: CARD_PAYMENT,
    cashAmountMinor: CASH_PAYMENT,
    currency: CURRENCY,
    cardPaymentReference: linkedPaymentAttempt,
    closedAt: new Date().toISOString(),
  });
}

// The approved ₦20,000 card payment, reported by the provider with the given RRN.
async function settleCardPayment(sale: RrnSale, rrn: string) {
  await api.sendDemoCardPayment({
    transactionReference: sale.providerReference,
    amount: CARD_PAYMENT,
    merchantReference: sale.paymentAttempt,
    rrn,
    transactionDate: today(),
  });
}

// The notice carries its own dispute ID, the RRN and date, the amount and the claim -
// no order ID, merchantReference or provider transactionReference.
async function sendRrnNotice(sale: RrnSale, rrn: string | undefined): Promise<string> {
  const { id } = await api.createDispute({
    amountMinor: CARD_PAYMENT,
    currency: CURRENCY,
    description: `Simulated RRN dispute notice ${sale.disputeId}`,
    providerDisputeReference: sale.disputeId,
    customerClaim: 'service not received',
    reasonCode: 'SERVICE_NOT_RECEIVED',
    rrn,
    originalTransactionDate: today(),
  });
  return id;
}

// A second ₦30,000 sale at the same moment with its own RRN: the lookup must never attach it.
async function seedLookalikeSale(runLabel: string | null) {
  const lookalike = newRrnSale(runLabel);
  await checkout(lookalike, lookalike.paymentAttempt);
  await settleCardPayment(lookalike, lookalike.rrn);
}

const rrnScenarios: Scenario[] = [
  {
    id: 'rrn-split-sale',
    title: 'RRN notice: split sale',
    setup: '₦30,000 restaurant sale paid ₦20,000 by card and ₦10,000 in cash, with the card payment attempt linked at checkout. A lookalike ₦30,000 sale happens at the same moment. The notice gives only the RRN and date.',
    expect: 'The matched ₦20,000 card payment is shown, then the ₦30,000 receipt with its card/cash split - never the lookalike. Approval stays blocked until evidence documenting the RRN declares the meal was provided.',
    run: async (runLabel) => {
      const sale = newRrnSale(runLabel);
      await checkout(sale, sale.paymentAttempt);
      await settleCardPayment(sale, sale.rrn);
      await seedLookalikeSale(runLabel);
      return sendRrnNotice(sale, sale.rrn);
    },
  },
  {
    id: 'rrn-missing',
    title: 'RRN notice: RRN missing',
    setup: 'A ₦30,000 sale exists, but the notice arrives without an RRN.',
    expect: 'Needs review: the notice has no RRN. No receipt is attached, even though a sale with the same amount exists.',
    run: async (runLabel) => {
      const sale = newRrnSale(runLabel);
      await checkout(sale, sale.paymentAttempt);
      await settleCardPayment(sale, sale.rrn);
      return sendRrnNotice(sale, undefined);
    },
  },
  {
    id: 'rrn-ambiguous',
    title: 'RRN notice: two payments share the RRN',
    setup: 'Two different approved card payments report the same RRN on the same date.',
    expect: 'Needs review: 2 approved card payments share the RRN. No receipt is attached.',
    run: async (runLabel) => {
      const sale = newRrnSale(runLabel);
      const other = newRrnSale(runLabel);
      await checkout(sale, sale.paymentAttempt);
      await settleCardPayment(sale, sale.rrn);
      await checkout(other, other.paymentAttempt);
      await settleCardPayment(other, sale.rrn);
      return sendRrnNotice(sale, sale.rrn);
    },
  },
  {
    id: 'rrn-no-link',
    title: 'RRN notice: no checkout link',
    setup: 'The card payment matches the RRN, but the till never recorded the payment attempt on the order.',
    expect: 'Needs review: no till order is linked to the payment attempt. No receipt is attached, even though an order with the same amounts exists.',
    run: async (runLabel) => {
      const sale = newRrnSale(runLabel);
      await checkout(sale, null);
      await settleCardPayment(sale, sale.rrn);
      return sendRrnNotice(sale, sale.rrn);
    },
  },
];

const transactionReferenceScenarios: Scenario[] = [
  {
    id: 'split-sale',
    title: 'Split sale',
    setup: 'Till order of ₦30,000 paid ₦20,000 by card and ₦10,000 in cash. The ₦20,000 card payment is disputed as "meal not received".',
    expect: 'The receipt is matched and its total still shows ₦30,000. Approval stays blocked until a selected evidence item declares the meal was provided.',
    run: async (runLabel) => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences(runLabel);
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
    run: async (runLabel) => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences(runLabel);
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
    run: async (runLabel) => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences(runLabel);
      await createSplitSaleOrder(`${orderNumber}-A`, cardReference);
      await createSplitSaleOrder(`${orderNumber}-B`, cardReference);
      await api.sendDemoCardPayment({ transactionReference: cardReference, amount: CARD_PAYMENT });
      return createMealNotReceivedDispute(cardReference, disputeReference);
    },
  },
  {
    id: 'notice-resent',
    title: 'Notice sent again',
    setup: 'The same dispute notice (same provider case ID) arrives twice, then a third time with a different amount.',
    expect: 'Still one case. The identical resend returns it unchanged; the different one is refused (409) and the case is flagged, keeping the original ₦20,000.',
    run: async (runLabel) => {
      const { orderNumber, cardReference, disputeReference } = newRunReferences(runLabel);
      await createSplitSaleOrder(orderNumber, cardReference);
      await api.sendDemoCardPayment({ transactionReference: cardReference, amount: CARD_PAYMENT });
      const disputeId = await createMealNotReceivedDispute(cardReference, disputeReference);
      await createMealNotReceivedDispute(cardReference, disputeReference);
      try {
        await createMealNotReceivedDispute(cardReference, disputeReference, CARD_PAYMENT + 500_000);
      } catch (error) {
        if (!hasStatus(error, 409)) {
          throw error;
        }
      }
      return disputeId;
    },
  },
  {
    id: 'manual-upload',
    title: 'DR-01 manual upload',
    setup: 'A dispute with no structured reason and no till records. You upload the bill yourself on the case page.',
    expect: 'Upload a bill, save a defence and preview. Edit the defence in a second tab, then approve in the first: 409. Preview again and approve, then edit the case and check the approved snapshot hasn\'t changed.',
    run: async (runLabel) => {
      const { cardReference, disputeReference } = newRunReferences(runLabel);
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

// DR-03B presets first: they are the newest flow under test.
export const scenarios: Scenario[] = [...rrnScenarios, ...transactionReferenceScenarios];
