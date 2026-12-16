# DR-M03 · Browser-to-database journey verification

**Date:** 2026-12-16 · **Where:** local only. No deployed URL was verified; every flow below
ran on a laptop against the isolated Docker demo database.

## Revisions

| Run | Revision | Result |
|---|---|---|
| Baseline | `d1d59f3` (main: DR-M02) | 6 passed, **1 failed** (stale defence overwrite, see below) |
| After fix | `1deb079` (DR-M03 fix + journeys) | **7 passed**, run twice in a row with fresh data each time |

## Stack

- **Frontend:** React via Vite dev server, `http://localhost:5173`, `/api` proxied to Spring
- **Backend:** Spring Boot, `demo` profile, `127.0.0.1:8080`, started from the revision under test
- **Database:** isolated Docker Postgres 16 (`compose.demo.yml`), `127.0.0.1:5433`,
  `dispute_resolver_demo`. It was reset from scratch during DR-M01 earlier the same day.
- **Browser:** headless Google Chrome 159.0.8154.59, driven by Playwright 1.49.1
- **Runtime:** Java 17.0.19, Node 26.5.0

## Commands

```bash
docker compose -f compose.demo.yml up -d --wait
(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo)
(cd frontend && npm run dev)
(cd frontend && npm run e2e)          # frontend/e2e/journeys.e2e.ts
```

## Outcomes

| # | Check | Baseline `d1d59f3` | After fix `1deb079` |
|---|---|---|---|
| 1 | **Smoke.** Open inbox, run the "RRN notice: split sale" preset, the new case appears in the inbox, open it. The disputed card amount (₦20,000), the matched card payment (MP-…, RRN as text with leading zeros, APPROVED) and the receipt (₦30,000 = ₦20,000 card + ₦10,000 cash, the right order rather than the lookalike sale) are all shown separately. A receipt-only "service not received" rebuttal is blocked on screen and **refused by the server (422)** with a current fingerprint. | Pass | Pass |
| 2 | Missing RRN, two payments sharing the RRN/date, and no checkout link: each shows "Till receipt: needs review" with its reason, with **no receipt and no matched payment** attached. | Pass | Pass |
| 3 | DR-01 manual upload: upload a bill, add an observation, save the defence, preview, approve. The snapshot shows the approved text, the live defence is edited, and the **snapshot reads back unchanged**. | Pass | Pass |
| 4 | Stale preview across two tabs: tab A previews, tab B saves a new defence, and tab A's approve is **refused** ("case changed", no approval page). Tab A's untouched editor then shows tab B's text. | Pass | Pass |
| 5 | Edited tab vs newer saved defence: tab B saves a newer defence, tab A (not reloaded) edits and saves. Tab A must keep its text, show the conflict choice, and **not overwrite** tab B's version. | **Fail.** Tab A's save overwrote tab B's newer defence. | Pass |
| 6 | Inbox filter survives a reload (`?status=OPEN`, Open stays selected). | Pass | Pass |
| 7 | Malformed and unknown links (`/disputes/g`, an unknown dispute, a malformed approval ID, an unknown route) show a plain "couldn't find" page with a way back to the inbox, and never Spring's internal text. | Pass | Pass |

## The bug found (check 5) and its fix

DR-M02 only detected a conflict when a reload brought the newer defence into the editor. A tab
that hadn't reloaded since another tab saved could still press Save and silently replace the
newer version.

Fix in `1deb079`: every defence save now sends `expectedDefenceText`, the saved text the edit
started from. The server locks the dispute row and refuses with **409 "Defence changed
elsewhere"** if the defence has changed since. The editor then reloads and shows its "Use the
newer saved version / Keep my text" choice. Saves that omit the field stay unconditional. It's
covered by 4 new backend integration tests and browser check 5.

## Not verified here

- Any deployed environment: there isn't one.
- Browsers other than Chrome.
- CI doesn't run these journeys yet, because they need the Docker database and a running
  backend. They're a local smoke test, run with `npm run e2e`.
