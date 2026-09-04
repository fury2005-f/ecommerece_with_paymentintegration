# Ultimate E-commerce — System Architecture

> **Status:** Phase 0 deliverable — the design contract. Nothing is built yet.
> Implementation (Phases 1–4) proceeds only after this is approved.

This document is the single source of truth that all four build agents (backend, infra,
frontend, integration/QA) work against. It defines service boundaries, the event schema,
which service owns which data, and exactly how Redis and Kafka are used.

---

## 1. What we're building and why

Three services, one event-driven system:

| Service | Role | Pre-existing? |
|---|---|---|
| **ecommerce-service** | Storefront backend: catalog, cart, checkout, **order state machine + checkout saga** | **New** |
| **bank-payment-service** | The bank service: opens accounts + takes deposits, debits a real bank account, keeps an append-only ledger, enforces idempotency; ships a small Bank Console UI | **New** — wraps the existing bank DB. Account-management surface added in §17 |
| **paysave-backend** | AI revenue-recovery engine: classifies failed payments, runs a bounded recovery workflow | Exists — **+ a Kafka adapter** |
| bank-management-system | The original Java Swing desktop admin app | Exists — **unchanged** |
| ecommerce-storefront | Customer-facing storefront UI (3D/motion) | **New** |
| paysave-frontend | The recovery-ops dashboard | Exists — unchanged |

The point of the exercise: **the e-commerce service never calls paysave or the bank
synchronously for anything that can be an event.** Checkout emits `PaymentRequested` and
moves on. The bank consumes it and emits `PaymentSucceeded` / `PaymentFailed`. paysave
subscribes to `PaymentFailed` exactly as it would in production and drives recovery on its
own clock, emitting `PaymentRecovered` / `PaymentRecoveryFailed` back onto the bus.

### Why the bank had to be wrapped, not called directly

`bank-management-system` as it exists is a **single-user Java Swing desktop app** talking to
MySQL over raw JDBC (`login.java` → `mainmenu.java` → `deposit`/`withdraw`/`balance` frames).
It has account balances and a working "insufficient balance" check — but **no API, no
service layer, no HTTP, no ledger table, no idempotency, nothing another process can call.**

We add a new **`bank-payment-service`** (Spring Boot) that talks to the **same MySQL `bank`
database and the same `account` table**. It adds a `payment_transaction` ledger and an
`idempotency_key` table, and exposes both a Kafka consumer (`PaymentRequested`) and a thin
REST surface. The Swing app keeps working against the same DB, untouched — a human teller
and the e-commerce rail simply act on the same accounts, which is realistic.

---

## 2. Services, stacks, ports

| Service | Stack | Datastore | Port(s) | Notes |
|---|---|---|---|---|
| ecommerce-service | Spring Boot 4.x, Java 21, spring-kafka, spring-data-jpa, spring-data-redis | **PostgreSQL** `ecommerce` | `8082` | Owns order state + saga |
| bank-payment-service | Spring Boot 4.x, Java 21, spring-kafka, spring-jdbc/JPA | **MySQL** `bank` (shared with Swing app) | `8083` | Real balance mutation + ledger |
| paysave-backend | Spring Boot 4.0.8, Java 21 (unchanged) + new `kafka` package | **MongoDB** `paysave` | `8081` | Kafka adapter auto-disables with no broker |
| bank-management-system | Java Swing (unchanged) | MySQL `bank` | desktop | `run.bat` still works standalone |
| ecommerce-storefront | React 19, Vite, TypeScript, Three.js, Anime.js | — | `5174` | Storefront + live "Systems" event view |
| paysave-frontend | React 19, Vite (unchanged) | — | `5173` | |
| Kafka | Confluent/Bitnami, **KRaft mode** (no ZooKeeper) | — | `9092` (`29092` internal) | 4 topics, see §4 |
| Redis | Redis 7 | — | `6379` | Cache + cart + rate limit + event dedupe |
| kafka-ui | provectuslabs/kafka-ui | — | `8090` | Browse topics/messages live for the demo |
| Prometheus + Grafana | *optional* | — | `9090` / `3000` | Behind an off-by-default compose profile |

---

## 3. Data ownership & polyglot persistence (justified)

Each service keeps its own database. This is **deliberate polyglot persistence**, not
incidental:

### PostgreSQL — `ecommerce-service`
**Tables:** `product`, `category`, `inventory`, `inventory_reservation`, `cart` (durable
snapshot only), `orders`, `order_item`, `order_saga`, `outbox`, `idempotency_key`,
`processed_event`.

**Why relational / why Postgres:**
- Catalog, orders, order-items, inventory are strongly relational with foreign keys and
  need real transactions.
- Inventory reservation needs `SELECT … FOR UPDATE` (pessimistic row locks) so two
  concurrent checkouts can't oversell the last unit — a document store makes this awkward.
- The **transactional outbox** pattern needs the domain write and the "event to publish"
  row to commit in one ACID transaction. Postgres does this cleanly.
- It's a **third distinct engine** (Mongo + MySQL + Postgres) so the polyglot story is
  genuine, not cosmetic.

### MySQL — `bank-payment-service` (shared `bank` DB)
**Existing tables (untouched):** `customer`, `account`, `admin`, `user`.
**New tables:** `payment_transaction` (append-only ledger: id, account_id, order_id,
direction `DEBIT|CREDIT`, amount_paise, status, idempotency_key, created_at),
`idempotency_key` (key PK, request_hash, response_json, outcome, created_at).

**Why MySQL / why here:**
- The ledger row and the `account.balance` decrement **must be one ACID transaction** — a
  debit that isn't recorded, or a record with no debit, is a corrupt ledger. Co-locating
  them in the same MySQL instance makes that a plain local transaction.
- MySQL is the store the system already uses for accounts. Forcing accounts into Postgres
  would mean rewriting the Swing app or running a sync — both worse.

### MongoDB — `paysave-backend` (unchanged)
**Collections:** `payments`, `failure_events`, `recovery_actions`, `audit_log`.

**Why document / why keep it:**
- `audit_log` is append-only and write-heavy (two rows — INTENT + OUTCOME — per decision).
- `failure_events` accrete fields through the recovery lifecycle (retry counts, link
  resend timestamps, escalation deadlines) — a schema that flexes.
- It already works; the recovery pipeline is not being rebuilt, only fed from a new source.

### Redis — **not a system of record**
Everything in Redis is a cache, a TTL'd session artifact, or a rate-limit counter. Losing
Redis degrades latency and forces re-login of carts; it never loses an order or a debit.

---

## 4. Kafka — topics, keys, producers, consumers

**KRaft mode** (no ZooKeeper). At-least-once delivery; every consumer is idempotent (§6).
All topics **keyed by `orderId`** so all events for one order land on one partition and
stay ordered. 3 partitions each (demo-scale), `min.insync.replicas=1` (single broker).

| Topic | Produced by | Consumed by | Event types on it |
|---|---|---|---|
| `order-events` | ecommerce-service | ecommerce-service (saga), observability SSE | `OrderCreated`, `OrderConfirmed`, `OrderFulfilled`, `OrderCancelled` |
| `inventory-events` | ecommerce-service | ecommerce-service (saga), observability | `InventoryReserved`, `InventoryReleased`, `InventoryReservationFailed` |
| `payment-events` | ecommerce-service, **bank-payment-service** | **paysave-backend**, ecommerce-service (saga), observability | `PaymentRequested`, `PaymentSucceeded`, `PaymentFailed` |
| `recovery-events` | **paysave-backend** | ecommerce-service (saga), observability | `PaymentRecovered`, `PaymentRecoveryFailed` |
| `<topic>.DLT` | Kafka error handler (`DeadLetterPublishingRecoverer`) | observability | poison messages after retries exhausted |

### Event envelope (every message on every topic)

```jsonc
{
  "eventId":   "b1e7…-uuid",        // dedupe key — consumers skip a repeat
  "eventType": "PaymentFailed",
  "occurredAt":"2026-09-03T10:15:30.120Z",
  "traceId":   "9f2a…-uuid",        // one per checkout attempt, flows across all services
  "orderId":   "ord_01H…",          // == Kafka message key
  "version":   1,
  "producer":  "bank-payment-service",
  "payload":   { /* type-specific, amounts always integer paise */ }
}
```

### Payload shapes (the contract — checked in as JSON Schema under `events/`)

| Event | Key payload fields |
|---|---|
| `OrderCreated` | `orderId, customerId, currency:"INR", totalPaise, lines:[{sku,qty,unitPaise}]` |
| `InventoryReserved` / `InventoryReleased` | `orderId, reservationId, lines:[{sku,qty}]` |
| `InventoryReservationFailed` | `orderId, shortfall:[{sku,requested,available}]` |
| `PaymentRequested` | `orderId, customerId, bankAccountId, amountPaise, idempotencyKey:"{orderId}:{attempt}", attempt` |
| `PaymentSucceeded` | `orderId, idempotencyKey, transactionId, amountPaise, attempt` |
| `PaymentFailed` | `orderId, idempotencyKey, attempt, reasonCode` (`insufficient_funds` \| `account_not_found` \| `limit_exceeded` \| `gateway_timeout`), `reasonDetail` |
| `PaymentRecovered` | `orderId, originalIdempotencyKey, recoveryStrategy` (`auto_retry`\|`payment_link`\|`alt_method`\|`human_override`), `paysaveFailureEventId` |
| `PaymentRecoveryFailed` | `orderId, paysaveFailureEventId, stoppingRule` (`risk_block_never_retried`\|`max_auto_retries_exhausted`\|`hard_stop_48h`\|`human_rejected`) |
| `OrderConfirmed` / `OrderFulfilled` / `OrderCancelled` | `orderId, reason?` |

`PaymentFailed.reasonCode` is intentionally the **same vocabulary paysave's
`RootCauseClassifier` already speaks** (`insufficient_funds`, `gateway_timeout`, …), so
paysave classifies our failures with zero new rules.

---

## 5. The checkout saga (orchestration) + compensations

`ecommerce-service` runs an **orchestrated** saga (a persisted state machine in the
`order_saga` table), not choreography. Justification for an interview: one service owns
order state, so compensation logic lives in one place and is far easier to reason about and
test than compensation scattered across services reacting to each other.

### States

`PENDING → INVENTORY_RESERVED → PAYMENT_PENDING → CONFIRMED → FULFILLED`
with branches `→ RECOVERING → (back to CONFIRMED | CANCELLED)` and `→ CANCELLED`.

### Happy path

```mermaid
flowchart TD
    A["POST /api/checkout<br/>(Idempotency-Key header)"] -->|"one Postgres tx:<br/>Order=PENDING + outbox row"| B[OrderCreated]
    B --> C{Reserve inventory<br/>SELECT … FOR UPDATE}
    C -->|ok| D[InventoryReserved]
    C -->|short| C2[InventoryReservationFailed] --> X1[Order=CANCELLED] --> X2[OrderCancelled]
    D --> E["PaymentRequested<br/>idempotencyKey = orderId:1"]
    E --> F["bank-payment-service<br/>one MySQL tx:<br/>check balance → debit account<br/>→ insert ledger row → insert idem key"]
    F -->|balance ok| G[PaymentSucceeded]
    F -->|balance short| H[PaymentFailed<br/>reasonCode=insufficient_funds]
    G --> I[Order=CONFIRMED] --> J[OrderConfirmed]
    J --> K["fulfillment (simulated delay)"] --> L[Order=FULFILLED] --> M[OrderFulfilled]
```

### Failure → recovery → re-confirm path

```mermaid
sequenceDiagram
    participant EC as ecommerce-service (saga)
    participant K as Kafka
    participant BK as bank-payment-service
    participant PS as paysave-backend

    EC->>K: PaymentRequested (orderId:1)
    K->>BK: consume
    BK->>BK: MySQL tx — balance < amount → no debit
    BK->>K: PaymentFailed (insufficient_funds)
    K->>EC: consume → Order = RECOVERING
    EC->>K: InventoryReleased  (compensation)
    K->>PS: consume PaymentFailed
    Note over PS: creates Payment{status=FAILED,<br/>source="ecommerce-checkout"}.<br/>Existing pipeline runs:<br/>classify → decide → orchestrate<br/>(bounded, audited)
    PS->>K: PaymentRecovered (strategy=auto_retry)  %% or PaymentRecoveryFailed
    K->>EC: consume
    EC->>EC: re-reserve inventory (SELECT … FOR UPDATE)
    alt inventory still available
        EC->>K: InventoryReserved
        EC->>K: PaymentRequested (orderId:2)  %% new idempotency key
        K->>BK: consume → (demo account now funded) → debit + ledger
        BK->>K: PaymentSucceeded
        K->>EC: Order = CONFIRMED → OrderConfirmed → fulfil → OrderFulfilled
    else sold out during recovery
        EC->>K: Order = CANCELLED → OrderCancelled
    end
```

On `PaymentRecoveryFailed` (paysave hit a stopping rule — e.g. `risk_block_never_retried`
or `hard_stop_48h`): `Order → CANCELLED`, emit `OrderCancelled`. Inventory already released.

### Compensation table

| Forward action | Compensating action | Trigger |
|---|---|---|
| Reserve inventory (decrement `available`, insert reservation) | Release inventory (increment `available`, mark reservation `RELEASED`) | `PaymentFailed`, or saga timeout |
| Debit bank account | `refund` = `CREDIT` ledger row + balance restore (idempotent on `refundKey`) | order cancelled *after* a successful debit (e.g. fulfilment impossible) |
| Order `PENDING`/`RESERVED` | Order `CANCELLED` + `OrderCancelled` | `InventoryReservationFailed`, `PaymentRecoveryFailed`, hard timeout |

> **Open item 1 (confirm at review):** the brief says "on failure, release inventory …
> on recovery success, re-confirm". Followed as written above. Trade-off: the item can
> sell out during the recovery window, so the *happy* recovery path becomes stock-dependent.
> Alternative: **hold** the reservation through `RECOVERING` and only release on final
> failure — makes recovery deterministic. Recommend the hold; will keep the brief's
> release-then-re-reserve if you prefer (it does demo compensation in both directions).

---

## 6. Idempotency (so retries never double-charge)

Three layers:

1. **Client → ecommerce `/api/checkout`**: `Idempotency-Key` header required. Stored in
   Postgres `idempotency_key` (key, request hash, saved response). A replay returns the
   stored response and never starts a second saga.
2. **ecommerce → bank (`PaymentRequested`)**: carries `idempotencyKey = "{orderId}:{attempt}"`.
   `bank-payment-service` inserts that key into MySQL `idempotency_key` **in the same
   transaction as the debit + ledger row** (unique constraint). A redelivered
   `PaymentRequested` (Kafka is at-least-once) finds the key already present and
   **re-emits the recorded `PaymentSucceeded`/`PaymentFailed` without touching the balance.**
3. **Every Kafka consumer**: before handling, `SET NX processed:{eventId} EX 86400` in
   Redis (and a Postgres `processed_event` fallback for the saga). Already-seen `eventId`
   ⇒ ack and skip.

**Transactional outbox** in ecommerce-service: domain write + `outbox` insert in one
Postgres tx; a `@Scheduled` relay polls unsent rows, publishes to Kafka, marks them sent.
Guarantees "committed in DB" ⇔ "event eventually on the bus".

---

## 7. Redis — the three required uses (+ how)

### 7a. Hot catalog read cache (cache-aside)
- `GET /api/products`, `GET /api/products/{id}` → check `cat:product:{id}` /
  `cat:list:{queryHash}` (JSON, TTL 60s). Miss ⇒ read Postgres, `SET` with TTL.
- Writes to a product or its inventory `DEL` the affected keys (explicit invalidation, not
  just TTL) so stock/price never shows stale after an admin edit.
- A mirrored `stock:{sku}` integer lets the storefront render "in stock / low stock / out"
  without hitting Postgres on every card. Source of truth stays the Postgres `inventory`
  row; the mirror is refreshed on every reservation/release event.

### 7b. Cart / session state (Redis-first)
- `cartId` minted into an `httpOnly` cookie on first visit.
- Cart lives at `cart:{cartId}` (Redis hash `sku → qty`), `EXPIRE` 7 days, bumped on every
  mutation.
- **On checkout** the cart is snapshotted into Postgres `order_item` rows (durable) and the
  Redis key is deleted.
- Rationale: carts are high-write, frequently abandoned, and cheap to lose — a natural fit
  for an in-memory store with TTL eviction, and it keeps that write traffic off Postgres.

### 7c. Rate limiter on `/api/checkout` and `/api/payments/**` — **token bucket**
- Implemented as a single **atomic Lua script** (`EVAL`) reading/writing
  `rl:{route}:{userId|ip}` = `{tokens, lastRefillMs}` with a key TTL.
- **Why token bucket over sliding-window-log or fixed-window:**
  - *vs sliding-window log:* the log stores one timestamp per request (O(n) memory per
    client); token bucket is two numbers, O(1).
  - *vs fixed / sliding-window counter:* those reject the 2nd of two legitimate rapid
    clicks ("did my checkout go through? *click again*") the moment the window is full.
    Token bucket keeps a small **burst allowance** (capacity) while still capping the
    long-run rate via the refill — which is exactly the tolerance a checkout button wants.
- Config (env-tunable): checkout ⇒ capacity `5`, refill `1 token / 10 s`; read APIs ⇒
  capacity `20`, refill `5 / s`. Over limit ⇒ `429` + `Retry-After` + structured log line.

### 7d. (bonus) Consumer idempotency store — `SET NX processed:{eventId}` (see §6.3).

---

## 8. Observability — so a payment failure is demoable live

- **Structured JSON logs (ECS format)** on `ecommerce-service` and `bank-payment-service`
  (`traceId`, `orderId`, `eventType`, `service` on every line). `paysave-backend` keeps its
  original plain-text console logging (it is otherwise unchanged). docker-compose collects
  stdout; `docker compose logs -f` is the zero-setup view.
- **kafka-ui** at `:8090` — browse every topic and message body during the demo.
- **Live event swimlane**: `ecommerce-service` exposes `GET /api/events/stream` (SSE) that
  emits every event it produces or consumes, with `traceId` and `orderId`. The storefront's
  **"Systems"** page renders this as lanes (Order · Inventory · Payment · Recovery) so you
  can watch `OrderCreated → InventoryReserved → PaymentRequested → PaymentFailed →
  [paysave] → PaymentRecovered → PaymentRequested → PaymentSucceeded → OrderConfirmed`
  scroll past in real time.
- **`GET /api/orders/{id}/timeline`** — the ordered event log for one order (mirrors
  paysave's existing payment-timeline screen).
- `/actuator/health` + `/actuator/prometheus` on all Spring services. Prometheus + Grafana
  exist behind the `observability` compose profile (off by default to keep the default
  `up` light).

---

## 9. One-command startup

```
docker compose up            # or:  ./run.sh   /   .\run.ps1   /   make up
```

Brings up (default): postgres, mysql, mongo, kafka (KRaft), redis, kafka-ui,
ecommerce-service, bank-payment-service, paysave-backend, ecommerce-storefront,
paysave-frontend — **11 containers**.

- **Compose profiles:** `core` (infra + 3 backends, no UIs), `full` (default, adds UIs +
  kafka-ui), `observability` (adds Prometheus/Grafana).
- **DB bootstrap** via container init scripts: MySQL runs the existing
  `sql/database_setup.sql` + `sql/sample_data.sql` **plus** the new `payment_transaction` /
  `idempotency_key` DDL; Postgres runs Flyway migrations on ecommerce-service boot; Mongo
  needs nothing.
- **`docker compose --profile seed up seed`** (one-shot): seeds ~24 demo products + stock
  in ecommerce, ensures demo bank accounts with known balances (one deliberately
  underfunded so `PaymentFailed → recovery` is reproducible every run), and calls paysave
  `POST /api/seed`.
- **Standalone still works:** the Swing app via `run.bat` against the same MySQL; paysave
  via `./mvnw spring-boot:run` — its Kafka adapter is `@ConditionalOnProperty(kafka.enabled)`
  and simply stays off with no broker, so paysave standalone behaves exactly as before.

---

## 10. What's real vs simulated (full note lives in `SIMULATED-VS-REAL.md`)

**Real:** the Kafka event flow and all consumers; the orchestrated saga and every
compensation; inventory reservation under pessimistic row locks; all three idempotency
layers; the transactional outbox; the **bank debit** (real MySQL `account.balance`
mutation + append-only `payment_transaction` ledger, one ACID tx); **account open + deposit**
with the same one-tx + idempotency guarantee (§17); **checkout against a real account
number the shopper enters**, debited from its real current balance; the order state
machine; Redis caching, cart, and the Lua token-bucket limiter; structured logs + SSE
event stream.

**Simulated:** no real card network — `bank-payment-service` *is* the payment rail; a
customer "pays" by debiting a real bank account (one they opened in the Bank Console, or a
seeded fixture). Fulfilment/shipping is a timed event, no warehouse. paysave keeps its
existing simulations (AUTO_RETRY outcome is a weighted random draw; notifications are
logged, not sent) — documented in its own README. Payment failures can *also* be **induced
deterministically** (the seeded underfunded fixture `A0002`, or an `x-force-failure` hint on
checkout) so the failure→recovery story reproduces on every run — now additive to the
real-balance path, not the only way in. The checkout account preview is one fail-open
synchronous call, off the money path (§17.2).

---

## 11. Repo layout (monorepo; git left to the owner)

```
ultimate_e_commerece/
├── ARCHITECTURE.md              ← this file
├── SIMULATED-VS-REAL.md         ← deliverable #3
├── docker-compose.yml
├── run.sh · run.ps1 · Makefile
├── .env.example
├── events/                      ← JSON Schema for every event envelope + payload (the contract)
├── infra/
│   ├── kafka/                   ← topic creation
│   ├── mysql/                   ← existing SQL + new payment tables
│   ├── postgres/                ← (Flyway lives in the service; this is just the DB)
│   └── observability/           ← prometheus.yml, grafana dashboards (optional profile)
├── ecommerce-service/           ← NEW — Spring Boot + Postgres
├── ecommerce-storefront/        ← NEW — React + Three.js/Anime.js
├── bank-payment-service/        ← NEW — Spring Boot, shares MySQL `bank`
├── bank-management-system/      ← UNCHANGED Swing app
└── paysave/
    ├── backend/  (+ src/main/java/com/paysave/kafka/  ← new package only)
    └── frontend/ (unchanged)
```

---

## 12. Agent split (Phase 1 — starts on approval)

| Agent | Owns |
|---|---|
| **Backend** | `ecommerce-service` (catalog, cart, checkout, order state machine, saga orchestrator, outbox, SSE); `bank-payment-service` (ledger, idempotency, charge/refund, Kafka consumer, REST); paysave `com.paysave.kafka` adapter (consume `PaymentFailed`, publish `PaymentRecovered`/`PaymentRecoveryFailed`) |
| **Infra** | `docker-compose.yml` + profiles; Kafka KRaft + topic init; Redis + the Lua token-bucket script; DB init scripts; `run.*` wrappers; kafka-ui; healthchecks + start ordering; `.env.example` |
| **Frontend** | `ecommerce-storefront` — storefront, PDP w/ 3D product view, cart, checkout, order tracking, "Systems" live swimlane. Applies the `frontend-design` skill before any UI code. |
| **Integration/QA** | `events/` JSON-Schema contract (written first, so producers/consumers can't diverge); cross-service contract tests; end-to-end happy path + failure→recovery path (compose/Testcontainers); a k6 load test on `/api/checkout` proving the token bucket + idempotency hold under concurrency |

All four work against this document + the `events/` contract. Check-in with the owner at
the end of each phase (architecture ✱ / backend+infra / frontend / integration+QA).

**Skills/plugins:** the applicable catalog skill is **`frontend-design`** (frontend
agent, Phase 3); `dataviz` if the Systems view becomes a richer dashboard. No
plugin-marketplace/install tool is exposed in this environment, so "install plugins from
the catalog" can't be actioned here — flagged for the owner.

---

## 13. Resolved decisions (owner-approved, Phase 0 sign-off)

1. **Inventory on `PaymentFailed`:** **HOLD** the reservation through `RECOVERING`.
   Release only on final failure (`PaymentRecoveryFailed` / timeout). Recovery is then
   deterministic — the item can't sell out from under a recovering order. `InventoryReleased`
   still fires in the failure→cancel path, so compensation is still exercised end-to-end.
2. **`PaymentRecovered` semantics:** it is a **signal for `ecommerce-service` to re-charge
   through `bank-payment-service`** with a fresh idempotency key `{orderId}:{attempt+1}`.
   Money movement stays real and idempotent. paysave's "recovered" is "a retry is
   warranted", not "money has moved".
3. **paysave scope:** the recovery pipeline (classifier / decision engine / orchestrator
   logic) is untouched. Additions: the new `com.paysave.kafka` package (consumer + producer,
   all `@ConditionalOnProperty("paysave.kafka.enabled")` — off by default); `pom.xml`
   (`spring-boot-starter-kafka`, `spring-boot-starter-actuator`); `application.properties`
   (the kafka block + `spring.mongodb.uri` for Boot 4); and one owner-approved demo knob —
   `RecoveryProperties.simulatedRetrySuccessRate` (default `null` = the real 0.55/0.70
   curve), read in one line of `RecoveryOrchestrator.simulateRetryOutcome`. With the kafka
   flag off and the knob unset, standalone paysave behaves exactly as before —
   **re-verified** in §16.
4. **Spring Boot 4.x** (`4.0.x`, matching paysave `4.0.8`) + Java 21 for both new services.
5. **Default `docker compose up`:** 11 containers; Prometheus/Grafana behind the
   `observability` profile only.
6. **Fulfilment:** a simulated timed event (`@Scheduled` / delayed publish), no warehouse.

### 13a. Laptop resource budget (owner flag)

11 containers is heavy for a laptop. Mitigations baked into infra:
- **Kafka in KRaft mode** — no separate ZooKeeper container (already the plan).
- **`mem_limit` / `cpus`** on every container in `docker-compose.yml` (Kafka 512m,
  each Spring service 512m, DBs 256–384m, Redis 128m, kafka-ui 256m, Vite dev 256m) —
  a documented total footprint, tunable via `.env`.
- **`core` profile** (infra + 3 backends, no UIs, no kafka-ui) as the low-RAM path;
  `full` is the default.
- Single-broker Kafka, `KAFKA_HEAP_OPTS=-Xmx256m`, topic RF=1, 3 partitions.
- Spring services build to a slim JRE base image (eclipse-temurin:21-jre) multi-stage.
- Healthcheck-gated `depends_on` so services don't hot-loop retry-crashing while Kafka boots.

---

## 14. Spring Boot 4 build notes (from Phase 4 bring-up)

Boot 4.0 **modularised its autoconfiguration** — where Boot 3 put everything in
`spring-boot-autoconfigure`, Boot 4 ships one autoconfig module per technology, and a raw
library on the classpath no longer wires itself. Bringing the stack up surfaced four of
these; all are fixed in the poms / config:

| Symptom at startup | Cause | Fix |
|---|---|---|
| `No qualifying bean of type 'com.fasterxml.jackson.databind.ObjectMapper'` | Boot 4 defaults to **Jackson 3** (`tools.jackson`); no Jackson-2 `ObjectMapper` bean is auto-created | explicit `JacksonConfig` `@Bean` (Jackson 2 + jsr310) in ecommerce & bank; paysave's adapter uses `org.json`, needs neither |
| `No qualifying bean of type '…KafkaTemplate'` | `org.springframework.kafka:spring-kafka` alone doesn't bring `spring-boot-kafka` autoconfig | depend on `spring-boot-starter-kafka` |
| Mongo connects to `localhost:27017`, ignoring `MONGODB_URI` | driver props moved from `spring.data.mongodb.*` to **`spring.mongodb.*`** (new `spring-boot-mongodb` module) | set both keys in `application.properties` |
| Postgres/MySQL: `relation "…" does not exist` — Flyway never ran | `org.flywaydb:flyway-core` alone doesn't bring `spring-boot-flyway` autoconfig | depend on `spring-boot-starter-flyway` |
| `spring.jackson.serialization.write-dates-as-timestamps` bind failure | that key binds to a **Jackson-3** enum that no longer has the feature | drop the `spring.jackson.*` block (Jackson 3 emits ISO-8601 by default) |

## 15. Phase 4 — verified end to end

`docker compose --profile full up` brings up **11 containers** (all healthy) on remapped
host DB ports (`.env`) to co-exist with other local stacks. Two suites under `infra/qa/`
(run via `make qa` / `./run.sh qa`) exercise the running system:

**`e2e.mjs` — all three scenarios through the real Kafka bus:**

| Scenario | Result |
|---|---|
| Happy path (funded `A0001`) | `OrderCreated → InventoryReserved → PaymentRequested → PaymentSucceeded → OrderConfirmed → OrderFulfilled`; order `FULFILLED` |
| `gateway_timeout` → recovery | order holds in `RECOVERING` (inventory **not** released), paysave AUTO_RETRY recovers, `PaymentRecovered` → re-charge `{orderId}:2` → `PaymentSucceeded` → `OrderConfirmed` (attempt 2) |
| forced `risk_block` | paysave never retries → `PaymentRecoveryFailed(risk_block…)` → `InventoryReleased` → `OrderCancelled` |

**`loadtest.mjs` — the critical path under concurrency:**

- *Rate limiter:* 40 concurrent `/api/checkout` from one client → 3–5 pass the token
  bucket, the rest get `429 + Retry-After`.
- *Idempotency:* 25 concurrent checkouts with **one** `Idempotency-Key` → exactly **one**
  order created; a later replay returns that same `orderId` from the stored response.
  (Required a fix: the `idempotency_key` insert now uses `INSERT … ON CONFLICT DO NOTHING`
  as the concurrency gate — Spring Data's `save()` on an assigned `@Id` does a `merge`,
  which let late-arriving duplicates become an UPDATE and commit their own order.)

**Demo tuning env** (compose only; all pre-existing knobs): `DETECTION_FIXED_DELAY_MS=3000`,
`RETRY_BACKOFF_MINUTES=0,0` (the live Kafka path is on the real clock, unlike the seed
path's virtual clock), `PAYSAVE_SIMULATED_RETRY_SUCCESS_RATE=1.0`.

---

## 16. Standalone re-verify (owner-requested)

The constraint "paysave and bank-management still function standalone" was checked, not
assumed, after all the Kafka / Boot 4 changes:

**`bank-management-system` (Java Swing app)** — compiles unchanged against its vendored
`mysql-connector-java-8.0.33.jar` (37 classes, `javac` clean). The shared MySQL `bank`
schema is byte-identical to `sql/database_setup.sql`: `customer` and `account` have the
exact original columns; `bank-payment-service`'s Flyway only *added* `payment_transaction`,
`payment_idempotency`, `flyway_schema_history` alongside. The Swing app only reads/writes
the legacy tables, so it is unaffected.
> Fixed in passing: `sql/database_setup.sql` declares `customer_name VARCHAR(10)` but
> `sql/sample_data.sql` inserts 11–14-char names — under MySQL 8 strict mode the sample
> insert aborts (pre-existing repo bug, hits anyone running the app's own setup). The infra
> copy `infra/mysql/01-database_setup.sql` widens the column to `VARCHAR(50)`; the app is
> indifferent to the width.

**`paysave-backend` with Kafka off** (`PAYSAVE_KAFKA_ENABLED` unset, a deliberately bogus
`KAFKA_BOOTSTRAP_SERVERS`, its own Mongo db): starts in 8.5 s, `/actuator/health` UP,
login + `POST /api/seed` run the full existing classify → decide → orchestrate pipeline
(57 payments, 31 failed, 21 recovered, 10 escalated — the README's documented shape).
**Zero** Kafka footprint in the logs — no `KafkaTemplate`, no consumer, no connection
attempt to the bogus broker; the `com.paysave.kafka` beans are absent
(`@ConditionalOnProperty` off). Zero ERRORs. Behaviourally unchanged.

---

## 17. Follow-up — banking as a standalone system (owner-requested)

The original build made the bank feel like an e-commerce fixture: checkout had a hardcoded
`A0001`/`A0002` dropdown, and the only way to create an account or add funds was the Swing
app or raw SQL. This follow-up makes `bank-payment-service` a complete system on its own and
makes checkout authenticate a real account against it.

### 17.1 What was added — not a new service

`bank-payment-service` is **extended**, not split. A deposit and an account-opening balance
are the same operation the debit path already implements — a `account.balance` change + an
append-only `payment_transaction` row that must commit in one MySQL transaction, under the
same `SELECT … FOR UPDATE` lock, keyed in the same `payment_idempotency` table. A separate
"bank-admin-service" would duplicate that transaction body or call back into this one over
HTTP, and add a container. So the service keeps its name and gains a surface:

| Method | Path | Notes |
|---|---|---|
| `POST` | `/accounts` | Open customer + account in one tx. Mints `C###` / `A####` from `MAX()` — the same sequence the Swing app's `autoId()` uses — with a retry loop on the id-allocation race (the unique constraint is the gate). Optional opening balance → an `OPENING` **CREDIT** ledger row. `Idempotency-Key` **required**. |
| `POST` | `/accounts/{id}/deposit` | `SELECT … FOR UPDATE`, `balance +=`, `DEPOSIT` **CREDIT** ledger row, all one tx. `Idempotency-Key` **required** — a retry re-emits the recorded result, never double-credits. |
| `GET` | `/accounts/{id}` | Balance + holder name + recent ledger (unchanged field names — the QA harness reads `balancePaise` / `recentLedger`). |
| `GET` | `/accounts/{id}/transactions?limit=` | Paged ledger, newest first. |

**Bank Console** — a self-contained page at `:8083/console` (a Spring static resource, no
build step, no new container) with three panels: open an account, deposit, look up balance +
ledger. This is the "I am a bank admin" surface; it is same-origin with the REST API.

**Schema** — Flyway `V2__account_management.sql`, touching **only this service's own tables**
(never the legacy `customer` / `account`): `payment_transaction.order_id` becomes nullable
(deposits/openings have no order) and a `channel` column (`PAYMENT` | `OPENING` | `DEPOSIT` |
`REFUND`) makes each ledger row self-describing. Existing rows default to `PAYMENT`. The
old 8-arg `PaymentTransaction.create(...)` still compiles and behaves identically, so the
Kafka debit path and its tests are untouched.

**Idempotency guarantees are extended, not weakened** — `createAccount` and `deposit` both
demand an `Idempotency-Key`, and the key row lands in `payment_idempotency` in the same
transaction as the ledger row + balance change. The three existing layers (§6) are unchanged.

### 17.2 Checkout uses a real account

- `CheckoutRequest.bankAccountId` is now **required** (400 if blank).
- The saga's `PaymentRequested` emission is **unchanged** — it already forwards the account
  id, and `PaymentProcessingService` already locks the real row and checks the real
  balance. Once a real id flows in, the real-balance debit that was always there is what runs.
- New `GET /api/checkout/account-preview?accountId=` → `ecommerce-service`'s `BankClient`
  (a `RestClient`, 2 s timeout) calls the bank's `GET /accounts/{id}` and returns
  `{found, holderName, balancePaise}`. **This is the first and only synchronous
  `ecommerce → bank` call.** It is a pre-flight UX confirmation only — **fail-open**: a 404,
  a timeout, or the bank being down all resolve to `found:false` and never block the order.
  The charge stays 100 % event-driven. Config: `app.bank.base-url` /
  `BANK_BASE_URL` (`http://bank-payment-service:8083` in compose); no `depends_on` edge, so
  the two services stay independently startable.
- The storefront checkout replaces the `A0001`/`A0002` `<select>` with a **text input** plus
  the soft preview line. The **force-failure** dropdown stays as an optional override.

### 17.3 `account_not_found` — no checkout-time rejection, no new bucket

A nonexistent account is **not** rejected before an event is emitted, and gets **no new
paysave root cause**. It rides the same `payment-events` path as any other failure:
`bank-payment-service` emits `PaymentFailed(reasonCode: account_not_found)` (already in the
envelope enum and `events/README.md`), and paysave's `ReasonCodeMapper` already maps it
→ `("invalid_card_number", "BAD_REQUEST_ERROR")` → the existing `RootCause.BAD_REQUEST`
bucket → `RecoveryDecisionEngine.decideLinkOnly()` (payment-link / re-enter-details, **never
auto-retried**). With no human to act on the link the ladder exhausts → escalation →
`PaymentRecoveryFailed` → `OrderCancelled`. Rationale: a hard 400 at checkout would be a
second failure path (the brief forbids it), and the preview is fail-open anyway, so the
event path must own this case regardless.

### 17.4 Still true

One-command startup unchanged (still 11 containers — the console is served by the existing
bank container). `bank-management-system` still runs standalone against the same MySQL,
its data model untouched. `docker compose up` → open the Bank Console, create an account,
deposit, then check out against it on the storefront. `infra/qa/e2e.mjs` gains two
scenarios: open + deposit + checkout against a real account (asserting the real balance
moved by exactly the order total), and a bogus account → `account_not_found` → recovery
pipeline → `OrderCancelled`.

---

## 18. Follow-up — end-user accounts, order history, cancel/return → refund

Storefront gained real end-user accounts so a shopper has an identity, a history, and can
undo an order. Auth is deliberately small — **no `spring-boot-starter-security`, no filter
chain**, so every pre-existing endpoint behaves exactly as before.

### 18.1 Auth

- `app_user` table (Postgres, `V2__auth_and_orders.sql`): `id uuid`, `email` (unique,
  lower-cased), `password_hash` (BCrypt via `spring-security-crypto` — the only new dep),
  `display_name`, `default_bank_account_id`.
- **Sessions in Redis** (§7b's "Redis-first session" made real): `session:{token}` → user
  id, 7-day **sliding** TTL (refreshed on each authed request). 256-bit random token in an
  `httpOnly`, `SameSite=Lax` `sid` cookie. Losing Redis = everyone re-logs-in; no order or
  debit is lost.
- `AuthController`: `POST /api/auth/{signup,login,logout}`, `GET/PUT /api/auth/me`.
  `AuthService.currentUser(request)` is a plain helper controllers call — there is no
  interceptor or global filter, so guest traffic is completely unaffected.
- **Guest checkout still works** unchanged. Signing in is additive: it's what gives you a
  history and the ability to cancel/return.

### 18.2 Order ownership + history

- `orders` gains `user_id uuid null` (null = guest) and `refunded_paise bigint`.
- Checkout stamps `user_id` when a session is present, uses the saved
  `default_bank_account_id` as a fallback, and sets `customer_id` to the user's email.
- `GET /api/orders` → the caller's own orders, newest first. `GET /api/orders/{id}` and
  `/timeline` return **404 to a non-owner when the order has a `user_id`** (never 403 — we
  don't confirm the id exists); a guest order (null `user_id`) stays open so the
  post-checkout tracking page works without an account.

### 18.3 Cancel / return → refund (authed-only, one event-driven path)

Owner-only — a refund moves real money, so it needs a session that owns the order, not just
possession of the (logged, shareable) order URL.

`POST /api/orders/{id}/cancel` (states `PENDING…CONFIRMED`) or `/return` (state
`FULFILLED`). One Postgres tx: the order goes to a **`CANCELLING`/`RETURNING` holding
state** and **one `RefundRequested`** is written to the outbox (`payment-events`). No money
or inventory is touched synchronously. Then:

```
ecommerce  RefundRequested ─▶ bank   RefundService.refundByOrder(orderId, "{orderId}:refund")
                                     ├─ finds the order's real SUCCESS DEBIT
                                     ├─ one MySQL tx: balance += amount, CREDIT ledger row
                                     │  (channel=REFUND), idempotent on the refund key
                                     └─ (no debit? → refunded:false, nothing moved)
bank       PaymentRefunded ─▶ ecommerce saga.onPaymentRefunded
                                     ├─ restock ACTIVE (reserved−) / COMMITTED (available+) lines
                                     ├─ orders.refunded_paise = amount; state → CANCELLED / RETURNED
                                     └─ InventoryReleased + OrderCancelled(user_cancelled) / OrderReturned
```

- **Only the real debit is refunded** — a synthetic `auto-settle` recovery-settlement
  credit is never given back (it was never the customer's money). `refundByOrder` selects
  the `DEBIT/SUCCESS` row, not the `CREDIT` one.
- **Idempotent** end to end: the refund key is unique in the ledger (same guarantee as the
  debit's idempotency key), the saga handler only acts from the holding state, and every
  consumer still dedupes on `eventId`. At-least-once redelivery never double-credits.
- **New events** (schemas + `events/README.md` updated): `RefundRequested` /
  `PaymentRefunded` on `payment-events`, `OrderReturned` on `order-events`.
  `paysave-backend` ignores all three — it only ever consumes `PaymentFailed`.
- Saga guards: `CANCELLING`/`RETURNING`/`RETURNED` are added to the early-return checks in
  `onPaymentSucceeded` / `onPaymentFailed` / `onPaymentRecoveryFailed`, so a late
  `PaymentRecovered` / `PaymentRecoveryFailed` for an order the user already cancelled is a
  no-op.

### 18.4 Storefront

`AuthProvider` context; a `/account` page (sign in ⇄ create account, then profile +
order-history list); nav shows the display name or "Sign in"; the order page shows
state-aware **Cancel** / **Return** buttons for the owner and the credited-back amount.
`docker compose up` still brings up the same 11 containers.
