# What's real vs simulated

In the spirit of paysave's own *"Known limitations — what is simulated"* section. Being
explicit about this matters more than pretending it's all live.

## Real — actually implemented, not decoration

| Area | What's real |
|---|---|
| **Event-driven flow** | Kafka (single-node KRaft), 4 topics keyed by `orderId`, a common envelope with `eventId` (dedupe) + `traceId` (cross-service correlation). The e-commerce service never calls the bank or paysave synchronously for anything on the event path. |
| **Checkout saga** | An orchestrated state machine persisted in Postgres (`order_saga`): `PENDING → INVENTORY_RESERVED → PAYMENT_PENDING → CONFIRMED → FULFILLED`, with `RECOVERING` and `CANCELLED` branches. Every forward step has a real compensating step. |
| **Inventory reservation** | Real `SELECT … FOR UPDATE` row locks in Postgres so two concurrent checkouts can't oversell the last unit. Held (not released) while an order is `RECOVERING`, per the design decision. |
| **The bank debit** | `bank-payment-service` really mutates `account.balance` in the **same MySQL `bank` database the Swing app uses**, and writes an append-only `payment_transaction` ledger row — both in one ACID transaction. A customer "paying" = a real balance decrement + ledger entry. |
| **The bank as a standalone system** | `bank-payment-service` also exposes real account management — `POST /accounts` (open a customer + account), `POST /accounts/{id}/deposit`, `GET /accounts/{id}` + `/transactions` — and a **Bank Console** UI at `:8083/console`. You can create a customer and put money in an account with no e-commerce order in sight. Deposits and account-opening balances get the **same** one-transaction balance-change + ledger-row + idempotency-key guarantee as the debit path. |
| **Checkout against a real account** | The storefront checkout takes a **bank account number the shopper types**, not a pick from a hardcoded list. `ecommerce-service` forwards it on `PaymentRequested`; the bank looks up that real account and debits the order total from its **real current balance**. Too little (or no such account) → a real `PaymentFailed` (`insufficient_funds` / `account_not_found`) down the existing recovery pipeline. |
| **End-user accounts + sessions** | Signup/login with a BCrypt-hashed password (`app_user` in Postgres). Sessions are real Redis entries (`session:{token}`, 7-day sliding TTL) behind an `httpOnly` cookie. Orders are stamped with `user_id`; `GET /api/orders` is scoped to the caller and a non-owner gets 404 on someone else's order. |
| **Cancel / return → refund** | `POST /api/orders/{id}/cancel` \| `/return` (owner-only) emits `RefundRequested`; the bank credits the order's **real** `DEBIT` back to `account.balance` + an append-only `REFUND` ledger row, one MySQL tx, idempotent on `{orderId}:refund`. The saga restocks inventory and books `orders.refunded_paise`. A synthetic auto-settle credit is **never** refunded. |
| **Idempotency** | Three layers: `Idempotency-Key` header on `/checkout`; `{orderId}:{attempt}` key persisted in the *same MySQL transaction* as the debit, so a redelivered `PaymentRequested` re-emits the recorded result and never re-charges; `SET NX processed:{eventId}` (Redis) + a `processed_event` table on every consumer. |
| **Transactional outbox** | Domain write + `outbox` row in one Postgres transaction; a relay publishes and marks sent — "committed in DB" ⇔ "event on the bus". |
| **Redis** | Cache-aside catalog reads with explicit invalidation, Redis-first carts with a 7-day TTL, and a token-bucket rate limiter (atomic Lua script) on `/checkout` and the read APIs. |
| **paysave recovery** | The existing classifier → decision engine → orchestrator pipeline runs **unchanged**. It consumes the `PaymentFailed` events off Kafka through the same entrypoints the Razorpay webhook uses, and emits `PaymentRecovered` / `PaymentRecoveryFailed` back. |
| **Observability** | Structured JSON logs (`traceId`/`orderId`/`eventType`), an SSE event stream, a per-order timeline endpoint, `/actuator/health` on every service, Kafka UI. |

## Simulated — and why

- **No real card network / payment gateway.** `bank-payment-service` *is* the payment rail.
  There is no Razorpay/Stripe live call anywhere in the e-commerce path. This is deliberate:
  it keeps the money movement real (a MySQL balance + ledger) and fully inspectable, which is
  the point of the exercise.
- **paysave keeps its own documented simulations.** `AUTO_RETRY` outcomes are a weighted
  random draw (there's no stored card token to silently re-charge); notifications are
  formatted and logged, not sent via a real provider. See
  [`paysave/README.md`](paysave/README.md) → *"Known limitations — what is simulated"*.
  These are unchanged — the Kafka adapter only feeds paysave and listens for its verdict.
- **The recovery re-charge "settles".** When paysave decides a failed payment is recoverable
  and the e-commerce saga re-charges (`{orderId}:{attempt+1}`), `bank-payment-service` books
  a synthetic `CREDIT` for any shortfall — representing "paysave's alternate-method / payment
  link flow delivered the funds" — then does the real `DEBIT`. The balance math and both
  ledger rows are real; the assumption that the customer's situation changed is the sim.
  Toggle off with `BANK_RECOVERY_AUTO_SETTLE=false` (then a still-underfunded account keeps
  failing until paysave hits a stopping rule and the order is cancelled).
- **Fulfilment / shipping** is a timed event (`SAGA_FULFILMENT_DELAY_SECONDS` later,
  `OrderFulfilled` is emitted and the order moves to `FULFILLED`). No warehouse, no carrier.
- **Demo payment failures can still be induced deterministically** — now an *addition* to
  the real-account path, not the only way in:
  - the default checkout path is a real account number with a real balance; if it's short,
    the `insufficient_funds` failure is real (a real balance `< amountPaise`);
  - the seed step still ensures two **fixture** accounts — `A0001` (₹50,000) and `A0002`
    (₹150, deliberately under-funded) — so the QA harness and the forced-failure walkthrough
    reproduce byte-for-byte every run;
  - a checkout may still carry a `forceFailure` hint (`gateway_timeout`, `risk_block`, …)
    that the bank honours without touching a balance — kept as an optional override.
  This mirrors paysave's own forced-escalation seed record.
- **The checkout account preview is best-effort.** `ecommerce-service` makes one synchronous
  call to the bank — `GET /accounts/{id}` — to show the shopper the holder + balance before
  they place the order. It is fail-open: an unknown account, a timeout, or the bank being
  down all resolve to "not confirmed" and never block checkout. It is *not* on the money
  path; the charge is still entirely event-driven, and a bad account still fails for real
  via `PaymentFailed(account_not_found)`.
- **The Java Swing `bank-management-system`** is not part of the running stack — it's a
  desktop GUI with no service interface. It still runs standalone (`run.bat`) against the
  same MySQL `bank` database; a human teller, the account-management API, and the e-commerce
  rail all act on the same `customer` / `account` rows, which is realistic — the API even
  mints `C###` / `A####` ids from the same sequence the Swing app's `autoId()` reads.
  `bank-payment-service` owns only its own tables (`payment_transaction`,
  `payment_idempotency`) and never alters the legacy `customer` / `account` schema.
- **Catalog product data** (≈24 products) is seeded with placeholder imagery.
- **Auth**: the e-commerce service now has real end-user accounts (BCrypt + Redis sessions)
  for order history and cancel/return — but it is intentionally minimal: no email
  verification, no password reset, no rate-limiting on login, no `spring-boot-starter-security`
  filter chain. Guest checkout still works with no account. paysave keeps its single
  hard-coded merchant-admin login (`admin` / `admin123`).
