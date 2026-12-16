# Dispute → card payment → till receipt

How a dispute notice is linked to the original card payment and the till receipt.
**Solid lines are implemented. Dashed lines are proposed or unverified.**

> **Synthetic until M13.** The RRN-based notice format (RRN + original transaction date, no
> order ID, `merchantReference` or provider `transactionReference`) and the webhook's `rrn` /
> `transactionDate` fields are a simulated fixture. They are not a claim about what Moniepoint
> actually sends. M13 validates them against a real sale and a real dispute notice.

```mermaid
flowchart LR
    subgraph Till["Merchant till (checkout)"]
        ORD["Till order<br/>ORD-…<br/>₦30,000 = ₦20,000 card + ₦10,000 cash"]
        ATT["Card payment attempt<br/>PAY-… (merchantReference)<br/>card part only"]
        ORD -- "recorded at checkout<br/>cardPaymentReference" --> ATT
    end

    subgraph Provider["Card provider (Moniepoint webhook)"]
        PAY["Card payment<br/>MP-… (transactionReference)<br/>RRN (text) + transaction date<br/>status APPROVED"]
    end

    subgraph Notice["Dispute notice"]
        DSP["Dispute<br/>DSP-… (provider dispute ID)<br/>₦20,000 disputed, claim"]
    end

    ATT -- "merchantReference on the payment" --> PAY

    DSP == "DR-03B: RRN + original date<br/>exactly one APPROVED payment<br/>(synthetic until M13)" ==> PAY
    DSP -- "DR-03: provider transactionReference" --> PAY
    PAY == "DR-03B: merchantReference → cardPaymentReference<br/>exactly one till order" ==> ORD
    PAY -- "DR-03: till recorded cardTransactionReference" --> ORD

    DSP -. "proposed (M13): fields confirmed from a real notice" .-> PAY
    PAY -. "proposed: explicit provider column when a 2nd provider exists" .-> PAY
```

## Identifiers: kept distinct, always text

| Identifier | Example (fresh per demo run) | Belongs to | Notes |
|---|---|---|---|
| Till order number | `ORD-DEMO-1A2B3C4D` | Till order | Unique per business |
| Card payment attempt | `PAY-DEMO-1A2B3C4D` | Till order (card part) and the payment's `merchantReference` | The checkout link. Unique per business; cash has none |
| Provider transaction reference | `MP-DEMO-1A2B3C4D` | Card payment | Repeat deliveries with the same value are one payment |
| RRN | `000000123456` | Card payment and the notice | 12 letters or digits, **text** so leading zeros survive. JSON numbers are rejected |
| Original transaction date | `2026-12-16` | Card payment and the notice | Must match exactly |
| Provider dispute ID | `DSP-DEMO-1A2B3C4D` | Dispute | Never used for matching |

## Which path a notice takes

1. **Notice has a provider `transactionReference` → DR-03 path.** The payment events with that
   reference, then the till order that recorded the same reference. This is unchanged and also
   used by DR-01 style disputes.
2. **No `transactionReference` → DR-03B path:**
   1. Find exactly one `APPROVED` card payment with the notice's RRN and original date.
   2. Read that payment's `merchantReference` (the card payment attempt).
   3. Find exactly one till order that recorded that attempt at checkout.

Every step is scoped to the **configured business**, and to the **one provider** this
prototype ingests. Payments live in the Moniepoint purchase-event table, so the provider is
implied by the table. If a second provider is added, payments need an explicit provider column
and the lookup must filter on it (proposed, dashed line).

## When nothing is attached ("Needs review", with the reason)

| Situation | Result |
|---|---|
| Notice has no RRN, or no original date | Needs review: payment can't be identified |
| No approved payment with that RRN and date **in this business** | Needs review (also covers the same RRN under another business) |
| Two or more different approved payments share the RRN and date | Needs review: ambiguous, both payments named |
| One payment reported with conflicting attempt references | Needs review |
| Payment has no `merchantReference` | Needs review: not linked to an order |
| No till order **in this business** recorded the attempt | Needs review (also covers an order linked only in another business) |

Amount and time are **never** used as a fallback. A same-amount sale at the same moment is never
attached. A matched receipt alone can't get a "service not received" rebuttal approved; that
check runs on the server.

Tests: `backend/src/test/.../RrnLookupIntegrationTests.java` (17 cases),
`TillReceiptIntegrationTests.java` (DR-03 path), and the browser journeys in
`frontend/e2e/journeys.e2e.ts`.
