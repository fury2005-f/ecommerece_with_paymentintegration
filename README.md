# Ultimate E-commerce

**[Try the live demo](https://ecommerece-with-paymentintegration.fury9916.workers.dev/)**

Choose **Yes, I have an account** and try sample account `A0001`, or create a demo account.
The hosted version uses Cloudflare Workers and D1 with simulated funds.

An event-driven system of three services that together run a storefront, a payment/ledger
rail, and an AI revenue-recovery engine — wired over Kafka, with Redis, a checkout saga,
and idempotent payments.

- **`ecommerce-service`** (new) — Spring Boot 4 + PostgreSQL. Catalog, cart, checkout, the
  order state machine and the **checkout saga** with compensating transactions.
- **`bank-payment-service`** (new) — Spring Boot 4 + MySQL. The bank: opens accounts and
  takes deposits, debits a real bank account, keeps an append-only ledger, enforces
  idempotency keys in the same transaction as the balance change. Wraps the database the
  original Swing app uses, and ships a small **Bank Console** UI at `:8083/console`.
- **`paysave/`** (existing, + a Kafka adapter) — Spring Boot 4 + MongoDB. Classifies failed
  payments and runs a bounded, audited recovery workflow. Now subscribes to `PaymentFailed`
  off Kafka and publishes `PaymentRecovered` / `PaymentRecoveryFailed` back.
- **`bank-management-system/`** (existing, untouched) — the original Java Swing desktop
  admin app. Still runs standalone against the same MySQL `bank` database.

Read **[`ARCHITECTURE.md`](ARCHITECTURE.md)** for the full design (service boundaries,
event schema, Redis/Kafka usage, the saga, polyglot-persistence rationale, diagrams) and
**[`SIMULATED-VS-REAL.md`](SIMULATED-VS-REAL.md)** for what's real vs simulated.

## Run it

Prerequisites: Docker Desktop running. ~4–5 GB free RAM for the full stack.

```bash
# Windows
.\run.ps1 up            # full stack + seed

# macOS / Linux
./run.sh up
```

`up` builds the images, starts the stack (Postgres, MySQL, Mongo, Kafka [KRaft], Redis,
Kafka UI, the 3 backends, the GLASSBOX storefront, the paysave dashboard), waits for
health, then seeds: ~24 demo products, two **fixture** bank accounts for the QA harness and
the forced-failure demo (`A0001` funded ₹50,000, `A0002` under-funded ₹150), and the paysave
demo batch. For a normal checkout, open your own account in the **Bank Console**
(http://localhost:8083/console) and enter its number at checkout.

Low-RAM variant (infra + 3 backends only, no UIs):

```bash
./run.sh core      # or  .\run.ps1 core
```

| | URL |
|---|---|
| paysave dashboard | http://localhost:8081 · `admin` / `admin123` |
| Bank Console | http://localhost:8083/console |
| Kafka UI | http://localhost:8090 |
| ecommerce API | http://localhost:8082/api |
| bank API | http://localhost:8083 |
| live event stream (SSE) | http://localhost:8082/api/events/stream |
| storefront (GLASSBOX) | http://localhost:5174 |

`./run.sh down` stops and removes everything. `./run.sh logs` tails all services.

## Demo: watch a payment fail and recover

```bash
# 1. happy path — funded account
curl -X POST localhost:8082/api/checkout -H 'Idempotency-Key: demo-1' -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-HDPH-01","qty":1}],"customerId":"CUST-1","bankAccountId":"A0001"}'

# 2. failure -> paysave recovery -> re-charge -> confirmed  (under-funded account)
curl -X POST localhost:8082/api/checkout -H 'Idempotency-Key: demo-2' -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-HDPH-01","qty":1}],"customerId":"CUST-2","bankAccountId":"A0002"}'

# 3. failure -> paysave stops (risk block) -> order cancelled
curl -X POST localhost:8082/api/checkout -H 'Idempotency-Key: demo-3' -H 'X-Force-Failure: risk_block' \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-HDPH-01","qty":1}],"customerId":"CUST-3","bankAccountId":"A0001"}'

# then, for any order id from the 202 responses:
curl localhost:8082/api/orders/<orderId>/timeline
```

Watch it live in the SSE stream, in Kafka UI, in `docker compose logs -f`, and — for the
recovery decisions — in the paysave dashboard.

## Tests

```bash
make test      # backend unit tests (needs a local JDK 21+)
```

## Repo layout

```
ARCHITECTURE.md · SIMULATED-VS-REAL.md · docker-compose.yml · run.sh · run.ps1 · Makefile
events/                     JSON Schema for every Kafka event (the contract)
infra/                      kafka topic init · mysql init · redis lua · observability
ecommerce-service/          NEW  — Spring Boot + Postgres
bank-payment-service/       NEW  — Spring Boot + MySQL (shares the bank DB)
bank-management-system/     unchanged Java Swing desktop app
paysave/                    existing — backend has a new com.paysave.kafka package only
```
