# PaySave — AI Revenue Recovery Agent

**Razorpay AI Buildathon — Track 03 (AI Revenue Recovery)**

PaySave is an agent that watches a merchant's payment stream, catches every **failed
payment** as revenue at risk, works out *why* it failed using a transparent rule-based
classifier, and runs a **bounded, auditable recovery workflow** to try to win the money
back — auto-retrying transient failures, resending payment links, nudging customers
toward alternate methods, and escalating to a human the moment a rule says stop.

Every money-moving decision is logged **before it executes (intent) and after (outcome)**,
so the dashboard can show — for a whole batch, not just one lucky example — how much
revenue was at risk, how much came back, and an honest list of what didn't.

> **Test mode only.** Every Razorpay key in this repo is a test-mode key (`rzp_test_…`).
> No live keys are used anywhere in code, config, or docs.

---

## Table of contents

- [Problem statement](#problem-statement)
- [Architecture](#architecture)
- [How root cause classification works](#how-root-cause-classification-works)
- [Recovery policy](#recovery-policy)
- [Stopping rules](#stopping-rules)
- [The audit trail](#the-audit-trail)
- [Data model](#data-model)
- [API reference](#api-reference)
- [Running it locally](#running-it-locally)
- [Wiring up real Razorpay test-mode webhooks](#wiring-up-real-razorpay-test-mode-webhooks)
- [Sample metrics from a batch run](#sample-metrics-from-a-batch-run)
- [The one gracefully-handled failure](#the-one-gracefully-handled-failure)
- [Guardrails](#guardrails)
- [Known limitations](#known-limitations--what-is-simulated)
- [Project structure](#project-structure)

---

## Problem statement

A failed payment is not just a support ticket — it's revenue sitting on the table.
Most merchants either do nothing (leave the money on the table) or blast every failure
with an identical "please try again" message regardless of *why* it failed, which
recovers less money and annoys customers who were never going to succeed a naive retry
(e.g. a risk-blocked payment).

PaySave treats every failed payment as a **classified, bounded workflow**: diagnose the
root cause first, then apply the one intervention that actually matches that cause,
inside hard limits that keep the agent honest — max 2 retries, max 1 link resend a day,
a 48-hour hard stop, and an absolute rule that a risk-blocked payment is never retried.

## Architecture

```mermaid
flowchart LR
    subgraph Ingest
        SEED[POST /api/seed\nsynthetic batch]
        WH[Razorpay test-mode\nwebhook]
    end

    SEED --> PAY[(payments)]
    WH --> PAY

    PAY -->|status=FAILED| DET[DetectionScheduler\n@Scheduled every 15s]
    DET --> CLS[RootCauseClassifier\nrule-based]
    CLS --> FE[(failure_events)]

    FE --> ENGINE[RecoveryDecisionEngine\npure function: event, now, policy -> next action]
    ENGINE --> ORCH[RecoveryOrchestrator]

    ORCH -->|AUTO_RETRY| SIM[simulated retry outcome]
    ORCH -->|PAYMENT_LINK_RESEND| RZP[Razorpay Orders / Payment Links API]
    ORCH -->|ALT_METHOD_NUDGE| NOTIF[NotificationService\nsimulated email/SMS/WhatsApp]
    ORCH -->|ESCALATE_HUMAN| QUEUE[Human review queue]

    ORCH --> RA[(recovery_actions)]
    ORCH -->|INTENT before / OUTCOME after| AUDIT[(audit_log)]

    RZP -.->|payment.captured webhook| WH

    QUEUE --> OVERRIDE[POST /recovery/:id/override\nhuman approve/reject]
    OVERRIDE --> AUDIT

    RA --> METRICS[MetricsService]
    FE --> METRICS
    METRICS --> API[REST API]
    AUDIT --> API
    API --> UI[React dashboard]
```

**Backend:** Java 21, Spring Boot 4, Spring Web (MVC), Spring Data MongoDB, Spring
Security (JWT), Spring's `@Scheduled` for the detection loop, Bean Validation, the
official `razorpay-java` SDK.

**Frontend:** React 19 + TypeScript, Vite, Tailwind CSS, Recharts, React Router, Axios.

**Database:** MongoDB — four collections: `payments`, `failure_events`,
`recovery_actions`, `audit_log`.

The **same code path** handles both ingestion routes: a payment that arrives via
`POST /api/seed` and one that arrives via a real Razorpay webhook both become a `Payment`
document with `status=FAILED`, and from there `DetectionScheduler` → `RootCauseClassifier`
→ `RecoveryDecisionEngine` → `RecoveryOrchestrator` treats them identically. The seed
path only differs in *when* things happen: it replays the same decision engine on a
backdated virtual clock (spread over the last ~3 days) so a fresh demo doesn't need to
wait 48 real hours to show a resolved batch — see [Known limitations](#known-limitations--what-is-simulated).

## How root cause classification works

`RootCauseClassifier` (`backend/src/main/java/com/paysave/service/RootCauseClassifier.java`)
is a **pure, rule-based function** — no ML model, no black box — that maps Razorpay's own
`error.code` / `error.reason` vocabulary to one of five explainable buckets, in a fixed
precedence order (risk block always wins; an unmapped reason is an honest `UNKNOWN`
rather than a guess):

| # | Rule fires on (`error.reason`, mostly) | Bucket | Recommended action |
|---|---|---|---|
| 1 | `risk_check_failed`, `fraudulent`, `risk_block`, … | `RISK_BLOCK` | **Never retried** — escalate immediately |
| 2 | `insufficient_funds`, `low_balance` | `INSUFFICIENT_FUNDS` | Alternate-method nudge, then a manual retry link |
| 3 | `card_declined`, `issuer_declined`, `authentication_failed`, `otp_failed` | `BANK_DECLINED` | Alternate-method nudge, then a manual retry link |
| 4 | `gateway_timeout`, `network_error`, `gateway_error`, `server_error` | `GATEWAY_TIMEOUT` | Immediate auto-retry (bounded) |
| 5 | `invalid_card_number`, `invalid_cvv`, `input_validation_failed`, … | `BAD_REQUEST` | Fresh payment link (don't retry bad input) |
| 6 | anything else | `UNKNOWN` | Escalate — don't guess |

Every classification returns a `(rootCause, confidence, reasoning)` triple, and the
`reasoning` string names the exact rule and signal that fired — it's written straight
into `failure_events.reasoning` and shown on the dashboard, so a judge (or a merchant)
never has to take the bucket on faith.

Unit tests: `backend/src/test/java/com/paysave/service/RootCauseClassifierTest.java`.

## Recovery policy

`RecoveryDecisionEngine` (`.../service/RecoveryDecisionEngine.java`) is the second pure
function in the pipeline: `decide(event, now, policy) -> Optional<next action>`. It has
no dependency on Mongo, Razorpay, or the clock beyond the `now` you pass it, which is
what makes it fully unit-testable and lets the seed replay reuse it on a virtual clock.

| Root cause | First action | If unresolved | If still unresolved |
|---|---|---|---|
| `RISK_BLOCK` | Escalate immediately | — | — |
| `UNKNOWN` | Escalate immediately | — | — |
| `GATEWAY_TIMEOUT` | Auto-retry (5 min backoff) | Auto-retry again (30 min backoff) | Escalate — `max_auto_retries_exhausted` |
| `INSUFFICIENT_FUNDS` / `BANK_DECLINED` | Alternate-method nudge | Payment link #1 | Payment link #2 after 24h, then 48h hard stop |
| `BAD_REQUEST` | Payment link #1 | Payment link #2 after 24h | 48h hard stop |

`RecoveryOrchestrator` takes the decision and executes exactly **one** side effect —
never more than the policy allows — then writes the INTENT/OUTCOME audit pair and
persists the new state, so a repeated call (scheduler tick, webhook re-entry, manual
retrigger) is always safe: it just checks the rules again and does nothing if nothing
is due yet.

Unit tests: `backend/src/test/java/com/paysave/service/RecoveryDecisionEngineTest.java`
— covers every stopping rule below individually.

## Stopping rules

Hard-coded in `RecoveryDecisionEngine` (defaults configurable, not the *policy itself*,
via `paysave.recovery.*` in `application.properties` / env vars):

1. **Max 2 automated retries per payment**, exponential backoff 5 min → 30 min
   (`max_auto_retries_exhausted` once hit).
2. **Max 1 recovery-link resend per customer per rolling 24h.**
3. **Hard stop and escalate after 48h with no recovery** (`hard_stop_48h`), whatever
   bucket the failure is in.
4. **`RISK_BLOCK` is never retried, ever** (`risk_block_never_retried`) — defense stays
   defense; this rule is checked before anything else in the decision engine.
5. **Every action is logged BEFORE it executes (intent) and AFTER (outcome)** — see below.

## The audit trail

`audit_log` is append-only. Every decision point — classification, each recovery
attempt, escalation, and every human override — writes **two** rows: an `INTENT` row
the moment the agent decides what it's about to do and why (before any side effect),
and an `OUTCOME` row once it's actually happened, with the result. `AuditService`
(`.../service/AuditService.java`) is the only place either row gets written.

The clearest place to see this is the **payment timeline** screen
(`GET /api/payments/{id}/timeline`, and the matching page in the dashboard) — it renders
`detection → diagnosis → each recovery attempt → outcome` in order, straight from
`audit_log`, nothing summarized or hidden.

## Data model

| Collection | Key fields |
|---|---|
| `payments` | `orderId`, `customerId/Name/Email/Phone`, `amount` (paise), `status`, `razorpayErrorCode/Reason/Description`, `source` (`seed`\|`webhook`\|`live-checkout`), `recovered`, `recoveredAmount` |
| `failure_events` | `paymentId`, `detectedAt`, `rootCause`, `confidence`, `reasoning`, `status`, `retryCount`, `linkResendCount`, `escalationDeadline`, `unrecoveredReason` |
| `recovery_actions` | `failureEventId`, `actionType`, `attemptNumber`, `scheduledAt`/`executedAt`, `outcome`, `stoppingRuleTriggered`, `paymentLinkUrl` |
| `audit_log` | `entityType/entityId`, `paymentId`, `correlationId`, `phase` (`INTENT`\|`OUTCOME`), `actor` (`agent`\|`human`), `intent`, `decisionReasoning`, `result` |

## API reference

All endpoints are under `/api` and (except `/api/auth/login` and `/api/webhooks/**`)
require `Authorization: Bearer <jwt>` from the login endpoint.

| Method & path | Purpose |
|---|---|
| `POST /api/auth/login` | Single merchant-admin login → JWT |
| `POST /api/seed` | **Dev/demo only.** Wipes and reloads the synthetic ≥50-record batch |
| `POST /api/webhooks/razorpay` | Razorpay test-mode webhook receiver (public, signature-verified) |
| `POST /api/payments/test-order` | Creates a **real** Razorpay test-mode order for a live checkout demo |
| `GET /api/payments` | List all payments |
| `GET /api/payments/{id}/timeline` | Full detection → diagnosis → recovery → outcome timeline for one payment |
| `GET /api/failures` | List failures, filterable by `rootCause` / `status` |
| `GET /api/failures/exceptions` | The honest list — escalated / unrecoverable failures |
| `GET /api/recovery/actions` | Every recovery action + outcome |
| `GET /api/recovery/queue` | Escalated cases waiting on human review |
| `POST /api/recovery/{failureId}/override` | Human approves (mark recovered) or rejects (close unrecoverable) |
| `GET /api/metrics/summary` | Revenue at risk, recovered, recovery rate, breakdown by root cause, trend |
| `GET /api/audit-log?paymentId=` | Full audit trail, optionally filtered to one payment |

## Running it locally

**Prerequisites:** Java 21+, Node 20+, a MongoDB instance reachable at
`mongodb://localhost:27017` (or set `MONGODB_URI`).

```bash
# Backend - http://localhost:8081
cd backend
./mvnw spring-boot:run          # mvnw.cmd on Windows

# Frontend (separate terminal) - http://localhost:5173, proxies /api -> :8081
cd frontend
npm install
npm run dev
```

Default demo login: **admin / admin123** (`paysave.auth.*` in `application.properties`,
override with `ADMIN_USERNAME` / `ADMIN_PASSWORD` env vars — this is intentionally a
single hard-coded merchant-admin account for the demo, not multi-tenant auth).

Then either:
- Click **"Reseed demo data"** in the sidebar (calls `POST /api/seed`), or
- `curl -X POST localhost:8081/api/seed -H "Authorization: Bearer $TOKEN"`

`server.port` defaults to **8081**, not 8080 — chosen only to dodge a port clash in the
dev environment this was built in; change freely via `PORT`.

## Wiring up real Razorpay test-mode webhooks

1. Get test-mode keys from the [Razorpay Dashboard](https://dashboard.razorpay.com/)
   (toggle **Test Mode**) → Settings → API Keys.
2. Set env vars before starting the backend:
   ```bash
   export RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxx
   export RAZORPAY_KEY_SECRET=xxxxxxxxxxxxxxxxxxxxxxxx
   export RAZORPAY_WEBHOOK_SECRET=xxxxxxxxxxxxxxxxxxxxxxxx
   ```
3. Dashboard → **Webhooks** → add `https://<your-tunnel>/api/webhooks/razorpay`,
   subscribe to at least `payment.failed` and `payment.captured`, and set the same
   secret as `RAZORPAY_WEBHOOK_SECRET`.
4. Call `POST /api/payments/test-order` to create a real test order, open it in Razorpay
   Checkout, and pay with a [test card that fails](https://razorpay.com/docs/payments/payments/test-card-upi-details/)
   (e.g. `4000 0000 0000 0002` for a decline) — the `payment.failed` webhook lands on
   `/api/webhooks/razorpay` and flows through the exact same pipeline as the seeded batch.

If `RAZORPAY_KEY_ID`/`SECRET` aren't set, `RazorpayService` logs a warning and falls back
to a clearly-labelled mock order/payment-link so the rest of the pipeline (classification,
stopping rules, audit trail, dashboard) still works end to end without live keys.

## Sample metrics from a batch run

One `POST /api/seed` run (57 payments: 31 failed, 20 succeeded, 6 pending), taken
straight from `GET /api/metrics/summary`:

| | |
|---|---|
| **Total revenue at risk** | ₹10,747 (31 failed payments) |
| **Total recovered** | ₹6,879 |
| **Recovery rate** | **64.0%** |
| **Escalated to human review** | 8 payments |
| **Avg. time to recovery** | ~7.2h |

**Breakdown by root cause:**

| Root cause | Count | At risk | Recovered | Recovery rate |
|---|---:|---:|---:|---:|
| Gateway timeout | 8 | ₹4,732 | ₹2,167 | 45.8% |
| Bank declined | 8 | ₹2,579 | ₹2,204 | 85.5% |
| Insufficient funds | 6 | ₹1,535 | ₹1,433 | 93.4% |
| Invalid details | 6 | ₹1,316 | ₹1,075 | 81.7% |
| Risk block | 3 | ₹585 | ₹0 | 0.0% (by design — never retried) |

Numbers move a little on every reseed (the "does the customer pay the resent link"
outcome is randomized), but the shape is stable: risk-blocked payments recover **0% by
design**, gateway timeouts recover roughly half (since two auto-retries aren't
guaranteed to catch a transient blip), and everything routed through a real recovery
link recovers 80%+.

## The one gracefully-handled failure

The seed batch always includes one payment (customer **Rahul Bansal**, ₹2,499,
`gateway_timeout`) that is deliberately forced to fail both automated retries — not left
to chance — so the escalation path is guaranteed to be demoable every run. Open its
timeline in the dashboard (Failures → find the escalated `GATEWAY_TIMEOUT` entry, or
Review Queue) to see: detection → classification → retry attempt 1 (fails) → retry
attempt 2 (fails) → `max_auto_retries_exhausted` → escalated to the human review queue,
with the full INTENT/OUTCOME audit pair for every step.

## Guardrails

- **Recovery, not dark patterns.** Every simulated message (`NotificationService`) is a
  plain statement of fact — no fake urgency, no fake scarcity, no countdown timers.
- **Defense stays defense.** `RISK_BLOCK` is checked first in the decision engine and is
  never retried, under any code path, seeded or live.
- **Bounded, not best-effort.** Every automated action is capped by a named rule (see
  [Stopping rules](#stopping-rules)); nothing loops indefinitely.
- **Explainable over clever.** The classifier is plain Java `if`/`switch` logic with a
  reasoning string per branch, not a model — see [How root cause classification works](#how-root-cause-classification-works).
- **Nothing hidden.** The [Exceptions](#the-audit-trail) view lists every unrecovered
  payment and the exact rule that stopped further action, front and center on the
  dashboard rather than buried in logs.

## Known limitations — what is simulated

Being upfront about this matters more than pretending it's all live:

- **Notifications are simulated.** `NotificationService` formats the exact email/SMS/
  WhatsApp message and logs it (and it's in the audit trail) instead of calling a real
  provider — there's no Twilio/SES account for a demo.
- **`AUTO_RETRY` outcomes are simulated.** Razorpay has no API to silently re-charge a
  customer's card server-side without a saved payment-method token, which this demo
  doesn't collect. The retry *decision* (when, how many, backoff) is real policy; the
  *result* is a weighted random draw (55% attempt 1, 70% attempt 2 — reflecting that a
  chunk of gateway timeouts are momentary), clearly labelled as simulated in
  `recovery_actions.notes` and the audit trail. The **payment-link and webhook paths are
  real** Razorpay test-mode API calls.
- **The seed batch runs on a virtual clock.** `SeedService` backdates `detectedAt` over
  the last ~3 days and replays the *same* `RecoveryDecisionEngine`/`RecoveryOrchestrator`
  used by the live webhook path, just passing it historical timestamps instead of
  waiting on the real 5min/30min/24h/48h clock — so a fresh demo shows a fully-resolved
  batch immediately instead of 48 real hours later.
- **Single merchant-admin auth**, plain-text credential comparison against one
  configured account — appropriate for this demo, not for production multi-tenant auth.

## Project structure

```
backend/    Spring Boot 4 (Java 21) API - src/main/java/com/paysave/{model,repository,security,service,web,config}
frontend/   React 19 + TypeScript + Vite + Tailwind + Recharts dashboard - src/{pages,components,lib,context}
```
