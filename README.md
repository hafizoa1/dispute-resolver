# dispute-resolver

| Folder | What |
|---|---|
| `backend/` | Spring Boot API (Java 17, Maven). Postgres, with Liquibase owning the schema. |
| `frontend/` | Merchant case page (React, TypeScript, Vite). Demo simulator to follow. |

`compose.demo.yml` and CI live at the repo root. **All backend commands below run from
`backend/`** unless shown otherwise.

## Frontend

With the backend running on port 8080:

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173, /api is proxied to Spring
npm run lint && npm test && npm run build   # lint, unit tests, typecheck and production build
```

If the saved defence changes elsewhere (for example in another tab) and the case reloads, an
untouched editor shows the newer text. An editor with unsaved edits keeps them, shows the newer
version, and blocks saving until you choose "Use the newer saved version" or "Keep my text".
Approval always needs a fresh preview of what is saved.

The home page is the disputes inbox (newest first, filter by Open/Resolved). Click a dispute to
open its case.

**Simulator** (`http://localhost:5173/simulator`): preset scenarios that create a till order, a
server-signed card payment and a dispute notice with fresh references, then link to the
merchant case. It only works when the backend runs with the `demo` profile (see "Demo sandbox"
below); otherwise it says demo mode is off.

## Run

Needs a local Postgres with a `disputes` database and a `dispute_resolver` role
(password `dispute_resolver`) - both are only defaults, override via `DB_URL`
/`DB_USERNAME`/`DB_PASSWORD` for anything beyond a laptop.

```bash
brew install postgresql@17
brew services start postgresql@17
createdb disputes
psql -d disputes -c "CREATE ROLE dispute_resolver LOGIN PASSWORD 'dispute_resolver';"
psql -d disputes -c "GRANT ALL PRIVILEGES ON DATABASE disputes TO dispute_resolver;"
psql -d disputes -c "GRANT ALL ON SCHEMA public TO dispute_resolver;"

cd backend
./mvnw spring-boot:run
```

Starts on http://localhost:8080. Liquibase runs its changelog
(`backend/src/main/resources/db/changelog`) on startup; Hibernate only validates
entities against it (`ddl-auto=validate`), it never generates DDL.

## Endpoints

| Method | Path                           | Description                                         |
|--------|--------------------------------|-----------------------------------------------------|
| POST   | `/api/disputes`                | Create a dispute                                    |
| GET    | `/api/disputes`                | List disputes, newest first (optional `?status=OPEN`) |
| GET    | `/api/disputes/{id}`           | Fetch a dispute by id                               |
| PATCH  | `/api/disputes/{id}`           | Update any of `transactionReference`, `amountMinor`, `currency`, `description`                 |
| POST   | `/api/disputes/{id}/evidence`  | Upload evidence (multipart: `file`, optional `description`) |
| GET    | `/api/disputes/{id}/evidence`  | List a dispute's evidence                           |
| PUT    | `/api/disputes/{id}/evidence/{evidenceId}/observation` | Merchant observation: `observationText`, `documentedTransactionReference`, optional `showsServiceDelivered` |
| GET    | `/api/disputes/{id}/evidence/{evidenceId}/file` | Download/preview an evidence file |
| GET    | `/api/disputes/{id}/case`      | Dispute + payment events + till receipt lookup + evidence |
| GET    | `/api/disputes/{id}/review`    | Gaps and plain-text draft                           |
| PUT    | `/api/disputes/{id}/defence`   | Save the merchant's defence text                    |
| POST   | `/api/disputes/{id}/defence/preview` | Preview content to approve (`evidenceIds`), with fingerprint and `approvalBlockers` |
| POST   | `/api/disputes/{id}/defence/approve` | Approve a current preview (`evidenceIds`, `fingerprint`): 409 if stale, 422 if blocked |
| GET    | `/api/disputes/{id}/defence/approvals/{approvalId}` | Frozen approved snapshot             |
| POST   | `/api/till-orders`             | Seed a synthetic till order for the configured business |

`POST`/`PATCH /api/disputes` also accept `providerDisputeReference`, `customerClaim`,
`responseDueAt` and `reasonCode` (`SERVICE_NOT_RECEIVED` or `OTHER`).

## Till receipt lookup (DR-03, synthetic)

The case view and review resolve **dispute → card payment → till receipt** within the
configured business. The dispute's `transactionReference` selects the card payment events. The
till order whose `cardTransactionReference` equals that reference is the receipt. The result is
`MATCHED` only when there is at least one `APPROVED` payment event, no conflicting events, and
exactly one till order with that reference. Anything else is `NEEDS_REVIEW` with a reason and no
receipt. Nothing is ever linked by amount or date. The disputed card amount and the receipt
total (card + cash) are reported separately.

For `SERVICE_NOT_RECEIVED` disputes, approval is refused (422, nothing saved) unless at least
one selected evidence item has `showsServiceDelivered: true` and a documented reference matching
the dispute's. The matched receipt and payment never count on their own. That flag is the
merchant's declaration and is not verified. Other reasons, and disputes with no `reasonCode`,
are unaffected.

Till orders are seeded through `POST /api/till-orders`, not a POS integration. Field names are
placeholders until a real merchant sale and dispute notice are verified.

### RRN-based notice (DR-03B, synthetic)

Some notices identify the card payment by **RRN + original transaction date** only, with no
order ID, `merchantReference` or provider `transactionReference`. This is a simulated notice
format, not a claim about what Moniepoint sends in production. A dispute with no
`transactionReference` is resolved in two steps, always within the configured business:

1. Find exactly one `APPROVED` card payment with that RRN and transaction date. Repeat
   deliveries of the same payment count once.
2. Follow that payment's `merchantReference`, the card payment attempt, to the till order that
   recorded it at checkout (`cardPaymentReference`, unique per business).

A missing RRN or date, two payments sharing the RRN and date, a payment with no attempt
reference, or an attempt with no linked order all return `NEEDS_REVIEW` with the reason. Nothing
is matched by amount or time. The RRN is always text (12 letters or digits), so leading zeros
survive, and a JSON number is rejected. Only the card part of an order can carry
`cardPaymentReference`, so cash is never a match candidate. Disputes that do have a
`transactionReference` keep the DR-03 path.

Synthetic fields: the webhook's `data.rrn` and `data.transactionDate`, and the dispute's `rrn`
and `originalTransactionDate`.

Flow diagram, identifier table and every needs-review case:
[docs/flows/dispute-to-receipt.md](docs/flows/dispute-to-receipt.md). RRN intake stays synthetic
until M13 validates it against a real notice.

## Duplicate dispute notices (M05B, synthetic)

One case per provider case ID (`providerDisputeReference`) on `POST /api/disputes`:

| Notice | Result |
|---|---|
| New case ID | `201`, a new case |
| Same case ID, same details (a replay) | `200`, the existing case, unchanged |
| Same case ID, materially different details | `409 "Conflicting notice"` with `disputeId` and `differences`. The existing case is **flagged** (`noticeConflict`), never overwritten |
| Different case IDs on the same payment | Separate cases |
| No case ID | Always a new case. Nothing is matched by RRN, payment or amount |

"Material" means the payment identifiers, amount, currency, reason, customer claim and
deadline. The free-text description isn't compared. Notices with the same ID arriving at the
same moment are serialised by a database lock, with a unique index as the backstop. A `PATCH`
can't move a case onto another case's ID (`409`). The notice format is still simulated.

The migration (`011`) stops with a clear message if a database already has two cases sharing a
case ID. It never deletes or merges them.

## Browser smoke tests

Real browser journeys (Playwright, headless Google Chrome) against the full stack: React ->
Spring (demo profile) -> Docker Postgres. Nothing is mocked, and every journey creates its own
data through the simulator with fresh references, so they can be re-run at any time.

```bash
# 1. Stack up (repo root)
docker compose -f compose.demo.yml up -d --wait
(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo)
(cd frontend && npm run dev)

# 2. In another terminal
cd frontend
npm run e2e
```

Covered: split sale appears in the inbox with separate amounts, and the server refuses a
receipt-only rebuttal; missing, ambiguous and unlinked matches attach no receipt; the DR-01
approved snapshot reads back unchanged; stale preview recovery across two tabs; an edited tab
can't overwrite a newer saved defence; the inbox filter survives a reload; broken links have a
way back; "what to do next" advice; resent notices; navigation. The journeys use your installed Google Chrome.

**Tests clean up after themselves.** Each run gets a label (`E2ERUN` + a UTC timestamp, e.g.
`E2ERUN20261217204031`) that the simulator puts into every reference it creates. When the run
ends, pass or fail, Playwright's teardown calls the demo-only `DELETE /api/demo/test-data?runLabel=…`,
which removes that run's disputes, evidence (records and files), approvals, till orders and card
payments. Each run also starts by sweeping up any labelled leftovers from an earlier run that was
killed before its teardown (`runLabel=E2ERUN` matches every run). Records you create by clicking
the simulator yourself carry no label and are never touched. One run at a time is assumed. Set `E2E_BROWSER_CHANNEL=chromium` to
use Playwright's own browser (`npx playwright install chromium`) instead.

## Databases

Three separate databases, never mixed:

| Database | Where | Used by | What a reset removes |
|---|---|---|---|
| `disputes` | local Postgres, port 5432 | `./mvnw spring-boot:run` (normal profile), your own dev work | No reset is provided. Tests are blocked from touching it. |
| `dispute_resolver_test` | local Postgres, port 5432 | `./mvnw test` only | Recreating it removes everything in it. Tests also delete their own fixture rows by prefix. |
| `dispute_resolver_demo` | Docker (`compose.demo.yml`), `127.0.0.1:5433` | the `demo` profile and the simulator | `down -v` removes **all** demo disputes, payments, till orders, evidence records and approvals. `rm -rf backend/uploads-demo` removes the demo evidence files. |

**Tests refuse to run against anything but a test database.** Every Spring test checks `DB_URL`
before it starts, which is before Liquibase or any fixture touches data. If `DB_URL` is unset, or
names a database that doesn't end in `_test` (such as `disputes` or `dispute_resolver_demo`), the
run fails with "Refusing to run database tests" and changes nothing.

```bash
# Create the test database once (local Postgres, same role as the app)
createdb -O dispute_resolver dispute_resolver_test

# Run the backend tests
cd backend
DB_URL=jdbc:postgresql://localhost:5432/dispute_resolver_test ./mvnw test

# Start the test database from scratch (removes everything in it)
psql -d postgres -c "DROP DATABASE IF EXISTS dispute_resolver_test WITH (FORCE);"
createdb -O dispute_resolver dispute_resolver_test
```

Demo and test data are synthetic only. Simulator presets generate fresh references on every run,
so a preset can be run repeatedly without collisions. Never load real merchant records into
either database.

## Demo sandbox (local only)

The synthetic seed endpoints exist **only under the `demo` profile**:
- `POST /api/till-orders` seeds a till order.
- `POST /api/demo/card-payments` takes `transactionReference`, `amount` and an optional
  `transactionStatus` (default `APPROVED`). It signs a synthetic purchase server-side and passes
  it through the real webhook path, so no secret goes to the browser.

The demo profile binds to `127.0.0.1` and uses its own Postgres database on port 5433. It never
touches the `disputes` dev database or the test database.

```bash
# From the repo root. Start (Docker Desktop must be running):
docker compose -f compose.demo.yml up -d --wait
(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo)   # Liquibase builds the schema

# Stop (data kept)
docker compose -f compose.demo.yml down

# Reset: stop the backend first, then delete all demo data and demo uploads
docker compose -f compose.demo.yml down -v && rm -rf backend/uploads-demo
docker compose -f compose.demo.yml up -d --wait   # empty database; the backend rebuilds the schema on start
```

Use fresh references (order number, card reference) for each scenario run. Reusing an order
number returns 409.

```bash
curl -X POST localhost:8080/api/disputes -H 'Content-Type: application/json' \
  -d '{"transactionReference":"txn_123","amountMinor":4999,"currency":"GBP","description":"Item never arrived"}'
```

```bash
curl -X POST localhost:8080/api/disputes/<id>/evidence -F file=@receipt.pdf -F description="Courier receipt"
```

Evidence files are written to `backend/uploads/` (configurable via `app.evidence.upload-dir`, git-ignored); max 10MB.

## Moniepoint purchase-event receiver (local prototype)

`POST /api/webhooks/moniepoint` receives purchase events for **one configured business**.
No provider credentials, outgoing payment calls, subscription setup, dispute import or bank
submission are included. A real Moniepoint-generated purchase event has not been tested.

The receiver verifies the Base64 HMAC-SHA256 signature using the **exact received bytes**,
then checks `data.businessId`. It saves purchase snapshots in `moniepoint_purchase_events`,
independently of disputes. The original JSON, its SHA-256 hash and receipt time are retained.
Nothing marks a dispute as won or proves service delivery.

This follows the [official POS webhook guide](https://teamapt.atlassian.net/wiki/spaces/EI/pages/1492648078/Webhooks),
reviewed 21 October 2026. Its amount description says minor units but its numerical example
is inconsistent. `amount_raw` therefore preserves the supplied integer **without conversion**;
confirm units and currency with a known sandbox purchase before mapping into monetary facts.
Payment status/code are retained as supplied, including pending/declined events. Missing or
empty transaction references remain unmatched; the raw record is not discarded. Differently
formatted provider timestamps stay in the original JSON until their timezone is confirmed.

### Try locally

In the terminal used to start the app (and the terminal used to send the sample), both in `backend/`:

```bash
# Synthetic local settings only. Use the real subscription secret/business ID for a provider test.
export MONIEPOINT_WEBHOOK_SECRET='local-synthetic-secret'
export MONIEPOINT_BUSINESS_ID='123'
./mvnw spring-boot:run
```

In the second terminal, with those same environment variables:

```bash
python3 scripts/send_moniepoint_sample.py
python3 scripts/send_moniepoint_sample.py           # same event: still only one saved row
python3 scripts/send_moniepoint_sample.py --tamper  # expect 401, no additional row
```

The script sends **invented signed fixtures**, not a Moniepoint sandbox payment. Inspect:

```sql
SELECT webhook_id, transaction_reference, amount_raw, transaction_status, received_at
FROM moniepoint_purchase_events;
```

| Response | Meaning |
|---|---|
| 204 | Purchase saved, exact redelivery acknowledged, or authenticated unsupported type ignored |
| 400 | Invalid JSON or purchase fields |
| 401 | Missing/invalid authentication |
| 403 | Purchase belongs to another business |
| 409 | Same webhook ID reused with different content; existing snapshot preserved |
| 413 | Body exceeds the local 64 KiB limit |
| 503 | Secret or business configuration missing |

The database unique constraint and `ON CONFLICT` make simultaneous retries idempotent by
`moniepoint-webhook-id`. Separate event IDs for the same transaction are **separate snapshots**,
not additional sales to sum. The header ID and body `eventId` are retained separately because
the documentation's examples do not always match. Timestamp participates in the signature;
there is no invented short expiry window that would reject delayed provider retries. Retain
event IDs for deduplication and confirm retry/replay policy before live use.

The sample payload is synthetic; the public example is a transfer, not a verified card purchase.
Actual purchase shape, optional references, amount units/currency, payment status semantics and
sandbox event generation still need verification. This is a local single-business prototype,
not merchant onboarding or a terminal app. For provider delivery, configure a public HTTPS
callback/tunnel and verify its subscription authentication against an actual event.

### Tests

Against the dedicated test database only (see "Databases"; any other `DB_URL` is refused):

```bash
DB_URL=jdbc:postgresql://localhost:5432/dispute_resolver_test ./mvnw test
```

New tests cover an independently calculated UTF-8 signature vector, byte/header tampering,
missing configuration, persisted raw data, malformed events, wrong business, concurrent retries,
conflicting event IDs and separate status snapshots. Integration tests clear rows with the
reserved `test-` webhook-ID prefix; use a test database.
