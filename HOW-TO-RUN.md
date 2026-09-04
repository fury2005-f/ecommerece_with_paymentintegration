# How to run this project

Everything needed to bring the system up from a cold machine, drive the demo, run the
tests, and take it back down. Windows / PowerShell is the primary path; bash/macOS/Linux
equivalents are given alongside.

> **TL;DR** — start Docker Desktop, then from this folder:
> ```powershell
> .\run.ps1 up
> ```
> Wait ~2–3 min (first time ~15 min — it builds the images). Then open
> **http://localhost:5174** (storefront) and **http://localhost:8081** (paysave dashboard,
> `admin` / `admin123`).

---

## 1. Prerequisites

| Need | Why | Check |
|---|---|---|
| **Docker Desktop, running** ("Engine running" in the tray) | runs all 11 containers | `docker ps` returns without error |
| **~5 GB free RAM** for the full stack (or use the `core` profile, ~3 GB) | 3 JVMs + Kafka + 3 DBs + Redis + 2 UIs | Task Manager |
| **~8 GB free disk on `C:`** for images + volumes | the first build downloads Maven + npm deps | — |
| Java 21+ and Node 20+ **only if** you want to run unit tests or the QA suites on the host | tests run outside Docker | `java -version`, `node --version` |

Nothing else needs installing — Postgres, MySQL, MongoDB, Kafka, Redis all run in
containers.

The host DB ports are remapped in `.env` (Postgres **5442**, MySQL **3316**, Mongo
**27027**, Redis **6389**) so they don't collide with anything else you have running. The
application ports (8081–8083), Kafka (9092), the storefront (5174), the paysave dashboard
(5173) and Kafka UI (8090) use their normal numbers.

---

## 2. Start everything (one command)

```powershell
.\run.ps1 up              # Windows PowerShell
```
```bash
./run.sh up               # macOS / Linux / Git Bash
make up                   # or via make
```

`up` does, in order:

1. copies `.env.example` → `.env` if `.env` is missing,
2. `docker compose --profile full up --build -d` — builds the 5 images (3 Spring Boot
   services multi-stage, 2 Vite dev servers) and starts 11 containers,
3. waits for `ecommerce-service`, `bank-payment-service`, `paysave-backend` to report
   healthy,
4. **seeds**: ~24 demo products in the storefront, two *fixture* bank accounts for the QA
   harness and the forced-failure walkthrough (`A0001` = ₹50,000 funded, `A0002` = ₹150
   deliberately under-funded), and the paysave demo batch. These fixtures are additive —
   the normal path is to open your own account in the **Bank Console** (below),
5. prints the URL list.

**First run is slow (~15 min)** — each Spring Boot image downloads its full Maven
dependency set inside the build container. Subsequent `up`s reuse the built images and take
~1–2 min. If it appears to hang, watch progress with `docker compose logs -f` in another
terminal.

### Low-RAM variant

```powershell
.\run.ps1 core            # infra + the 3 back-end services only, no UIs, no Kafka UI
```

### With Prometheus + Grafana (optional)

```bash
docker compose --profile full --profile observability up --build -d
# Prometheus  http://localhost:9090      Grafana  http://localhost:3000  (anonymous admin)
```

---

## 3. What comes up

| Service | URL | Notes |
|---|---|---|
| **Storefront (GLASSBOX)** | http://localhost:5174 | the shop + the live "Systems" event view |
| **Bank Console** | http://localhost:8083/console | open an account, deposit, view balance + ledger — standalone, no e-commerce needed |
| **paysave dashboard** | http://localhost:8081 | login `admin` / `admin123` |
| **Kafka UI** | http://localhost:8090 | browse topics / messages |
| ecommerce API | http://localhost:8082/api | |
| bank API | http://localhost:8083 | |
| paysave API | http://localhost:8081/api | |
| live event stream (SSE) | http://localhost:8082/api/events/stream | raw feed |
| Postgres / MySQL / Mongo / Redis | `localhost:5442 / 3316 / 27027 / 6389` | for a local DB client |

Check status any time:
```powershell
.\run.ps1 ps                     # or: docker compose ps
docker compose ps --format 'table {{.Service}}\t{{.Status}}'
```
`kafka-init` will show **Exited (0)** — that's correct, it's a one-shot that creates the
topics and stops.

---

## 4. Re-seed (if you wiped data or want a clean slate)

The `up` command seeds automatically. To re-run it by hand:

```powershell
.\run.ps1 seed
```

Or the individual calls:
```bash
curl -X POST http://localhost:8082/api/dev/seed          # storefront catalogue (wipes + reloads 24 products)
curl -X POST http://localhost:8083/dev/seed              # bank fixture accounts A0001 / A0002 (QA + forced-failure demo)

# paysave: needs a token
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
curl -X POST http://localhost:8081/api/seed -H "Authorization: Bearer $TOKEN"
```

PowerShell version of the paysave seed:
```powershell
$t = (Invoke-RestMethod -Method Post http://localhost:8081/api/auth/login `
  -ContentType 'application/json' -Body '{"username":"admin","password":"admin123"}').token
Invoke-RestMethod -Method Post http://localhost:8081/api/seed -Headers @{ Authorization = "Bearer $t" }
```

---

## 5. Drive the demo

### 5a. From the storefront (easiest)

1. **Open a bank account first.** Go to the **Bank Console** (http://localhost:8083/console),
   "Open an account" with an opening balance (or open at ₹0 and use "Deposit funds"), and
   note the account number it returns (e.g. `A0006`). This is a real account in the bank's
   MySQL — nothing about e-commerce is involved yet.
2. Open http://localhost:5174, add a product to the cart, go to **Checkout**.
3. In **Payment**:
   - **Bank account number** — type the account you just created. On blur the page confirms
     the holder + balance (a soft check — an unknown account or an unreachable bank never
     blocks the order; it fails for real through the recovery pipeline instead).
   - **Force a failure** (optional override) — `gateway_timeout` (paysave auto-retries →
     confirms), `risk_block` (paysave never retries → order cancels), `limit_exceeded`.
     Leave as "None" for the real-balance path.
4. Place the order — you land on the order page and watch each event arrive live. If the
   account is short on funds (or doesn't exist), the order holds in `RECOVERING` and paysave
   works it, exactly as with the fixture `A0002`.
5. Open **Systems** (http://localhost:5174/systems) to see the whole bus: every trace as a
   4-lane swimlane (Order · Inventory · Payment · Recovery). Click any dot for the raw
   event envelope.

### 5a-bis. Accounts, order history, cancel / return

- **Sign in** (top-right nav → `/account`): create an account (email + password ≥ 8), or
  log in. A guest checkout still works — you just won't have a history or be able to
  cancel/return.
- Once signed in, checkout stamps the order with your account and (optionally) prefills your
  saved default bank account. `/account` lists every order you've placed.
- On an order you own: **Cancel** (before it ships) or **Return** (after it's fulfilled).
  Either emits `RefundRequested`; `bank-payment-service` credits the real debit back to your
  bank account (a `REFUND` ledger row), the order goes `CANCELLED`/`RETURNED`, inventory is
  restocked, and the credited amount shows on the order + in your history.
- By curl:
  ```bash
  # sign up (keeps the session cookie in cookies.txt)
  curl -s -c cookies.txt -X POST localhost:8082/api/auth/signup \
    -H 'Content-Type: application/json' \
    -d '{"email":"me@example.com","password":"hunter2hunter2","displayName":"Me"}'
  # check out as that user (send the cookie); then list + return
  curl -s -b cookies.txt -X POST localhost:8082/api/checkout \
    -H 'Idempotency-Key: acct-1' -H 'Content-Type: application/json' \
    -d '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"bankAccountId":"A0006"}'
  curl -s -b cookies.txt localhost:8082/api/orders
  curl -s -b cookies.txt -X POST localhost:8082/api/orders/<orderId>/return
  ```

### 5b. From curl

**Open a real account and fund it** (idempotent — the `Idempotency-Key` header is required
on both calls; amounts are integer paise):

```bash
# open an account with ₹1,000
curl -s -X POST localhost:8083/accounts \
  -H 'Idempotency-Key: acc-open-1' -H 'Content-Type: application/json' \
  -d '{"customerName":"Ravi Kumar","accountType":"Current","openingBalancePaise":100000}'
#   → {"accountId":"A0006","customerId":"C006","balancePaise":100000, ...}

# add ₹5,000 more
curl -s -X POST localhost:8083/accounts/A0006/deposit \
  -H 'Idempotency-Key: acc-dep-1' -H 'Content-Type: application/json' \
  -d '{"amountPaise":500000,"note":"top-up"}'

curl -s localhost:8083/accounts/A0006                 # balance + holder + recent ledger
curl -s localhost:8083/accounts/A0006/transactions    # full ledger, most recent first

# then check out against it — the bank debits A0006's real balance
curl -X POST localhost:8082/api/checkout \
  -H 'Idempotency-Key: demo-real-1' -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"customerId":"c9","bankAccountId":"A0006"}'
```

**The forced-failure / fixture scenarios** (the seeded `A0001` / `A0002` still exist for
this):

```bash
# 1. HAPPY PATH — funded account, clears first time
curl -X POST localhost:8082/api/checkout \
  -H 'Idempotency-Key: demo-happy-1' -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"customerId":"c1","bankAccountId":"A0001"}'
#   → order goes PENDING → INVENTORY_RESERVED → PAYMENT_PENDING → CONFIRMED → FULFILLED

# 2. FAILURE → RECOVERY → CONFIRMED  (gateway_timeout; paysave AUTO_RETRY recovers it)
curl -X POST localhost:8082/api/checkout \
  -H 'Idempotency-Key: demo-recover-1' -H 'X-Force-Failure: gateway_timeout' \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"customerId":"c2","bankAccountId":"A0001"}'
#   → PAYMENT_PENDING → RECOVERING (inventory HELD) → paysave recovers → re-charge (attempt 2)
#     → CONFIRMED → FULFILLED

# 3. FAILURE → RECOVERY FAILS → CANCELLED  (risk_block; paysave never retries)
curl -X POST localhost:8082/api/checkout \
  -H 'Idempotency-Key: demo-cancel-1' -H 'X-Force-Failure: risk_block' \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"customerId":"c3","bankAccountId":"A0001"}'
#   → RECOVERING → PaymentRecoveryFailed → InventoryReleased → CANCELLED

# also: an under-funded account (₹150) with an order over ₹150 → insufficient_funds
curl -X POST localhost:8082/api/checkout \
  -H 'Idempotency-Key: demo-short-1' -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"customerId":"c4","bankAccountId":"A0002"}'
```

Inspect an order and its full event timeline (use an `orderId` from a 202 response):
```bash
curl localhost:8082/api/orders/<orderId>
curl localhost:8082/api/orders/<orderId>/timeline
```

Watch it happen, live, in any of:
```bash
docker compose logs -f                       # all services
docker compose logs -f ecommerce-service     # one service
curl -N localhost:8082/api/events/stream     # the raw SSE feed
# or the Systems page, or Kafka UI
```

PowerShell equivalent of a checkout call:
```powershell
Invoke-RestMethod -Method Post http://localhost:8082/api/checkout `
  -Headers @{ 'Idempotency-Key'='demo-happy-1'; 'X-Force-Failure'='' } `
  -ContentType 'application/json' `
  -Body '{"items":[{"sku":"ELEC-SPKR-02","qty":1}],"customerId":"c1","bankAccountId":"A0001"}'
```

---

## 6. Run the tests

### Live end-to-end + load tests (against the running stack — needs Node on the host)

```powershell
.\run.ps1 qa
```
```bash
node infra/qa/e2e.mjs        # all 3 scenarios through real Kafka; exits 0 if all pass
node infra/qa/loadtest.mjs   # token-bucket rate limiter + idempotency under concurrency
make qa                      # both
```

### Unit tests (need JDK 21+ on the host; no Docker required)

```bash
make test
# or individually:
cd bank-payment-service && ./mvnw test        # 15 tests (payment rail + account management)
cd ecommerce-service     && ./mvnw test        # 11 tests (saga incl. refund/return)
cd paysave/backend       && ./mvnw test        # 34 tests
```
On Windows use `.\mvnw.cmd test` inside each folder.

---

## 7. Common operations

```bash
# tail logs
docker compose logs -f [service]

# restart one service (picks up an env change, not a code change)
docker compose --profile full up -d <service>

# rebuild + restart one service after a CODE change
docker compose --profile full up -d --build <service>
#   (the storefront is bind-mounted — UI edits hot-reload, no rebuild needed;
#    a `docker compose restart ecommerce-storefront` is enough if HMR misses one)

# stop + remove everything, KEEP the data volumes
.\run.ps1 down
docker compose --profile full --profile observability down

# stop + remove everything AND wipe all DB data (fresh start next time)
docker compose --profile full down -v

# just pause/stop without removing (rarely needed)
docker compose stop
docker compose start
```

> **Don't use Docker Desktop's "Pause" button on this project** — it trips over the
> one-shot `kafka-init` container ("container is not running"). Use `down` / `stop`.

---

## 8. Standalone modes (the two originals, without the rest of the system)

**paysave, on its own (no Kafka, no e-commerce):** it's unchanged from before this project.
Needs a MongoDB. With the stack's Mongo up:
```bash
cd paysave/backend
PORT=8081 MONGODB_URI=mongodb://localhost:27027/paysave ./mvnw spring-boot:run
```
The Kafka adapter stays off (`PAYSAVE_KAFKA_ENABLED` defaults to `false`) — no broker
needed, behaviour identical to before.

**bank-management-system (Java Swing desktop app):** unchanged. It expects its own MySQL —
see `bank-management-system/QUICK_START.md`. It connects to `jdbc:mysql://localhost:3000/bank`
(edit the connection string in `src/bank/*.java` for a different host/port), then:
```bash
cd bank-management-system
javac -cp "mysql-connector-java-8.0.33.jar" -d out src/bank/*.java
java  -cp "mysql-connector-java-8.0.33.jar;out" bank.login     # ';' on Windows, ':' on *nix
```
It reads/writes only the legacy `customer` / `account` tables; `bank-payment-service` only
*adds* tables to the same schema, so both can share one MySQL.

---

## 9. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `up` fails: **port is already allocated** | Another process holds a port. DB host ports are already remapped in `.env`; if 8081–8083 / 9092 / 5173 / 5174 / 8090 clash, edit the matching `*_PORT` in `.env` and `up` again. |
| A back-end container is **`Restarting` / `unhealthy`** | `docker compose logs <service>` — look for `APPLICATION FAILED TO START`. All known Boot-4 wiring issues are already fixed; a fresh failure is usually a DB not ready yet — give it a minute, or `docker compose up -d <service>` to retry. |
| **Disk fills up** during the first build | The in-container Maven downloads are large. Free space, then `docker builder prune -af` + `docker image prune -af`, then `up` again. |
| `docker compose pause` errors with **"container is not running"** | That's the exited one-shot `kafka-init`. Use `down` or `stop`, not pause. |
| Storefront shows **"Couldn't reach the catalogue"** | `ecommerce-service` isn't up yet, or wasn't seeded. Wait for healthy, then `.\run.ps1 seed`. |
| Recovery scenario **stuck in `RECOVERING`** for minutes | The compose file already sets `RETRY_BACKOFF_MINUTES=0,0` and `PAYSAVE_SIMULATED_RETRY_SUCCESS_RATE=1.0` for a fast, deterministic demo. If you changed those, revert them in `.env` / `docker-compose.yml`. |
| Everything's slow / laptop struggling | Use `.\run.ps1 core` (drops the 2 UIs + Kafka UI), or lower the `LIMIT_*_MEM` values in `.env`. |
| `docker compose exec` mangles paths on Windows/Git Bash | Prefix the command with `MSYS_NO_PATHCONV=1`. |

---

## 10. Configuration knobs (`.env`)

Copy `.env.example` → `.env` and edit. Highlights:

| Var | Default | Effect |
|---|---|---|
| `*_PORT` | see file | host ports for every service / DB |
| `LIMIT_KAFKA_MEM` / `LIMIT_SERVICE_MEM` / `LIMIT_DB_MEM` / … | 512m / 512m / 384m / … | per-container RAM caps |
| `RL_CHECKOUT_CAPACITY` / `RL_CHECKOUT_REFILL_*` | 5 / 1 per 10s | checkout rate-limiter (token bucket) |
| `CATALOG_CACHE_TTL_SECONDS` | 60 | Redis catalogue cache TTL |
| `SAGA_PAYMENT_TIMEOUT_SECONDS` / `SAGA_FULFILMENT_DELAY_SECONDS` / `SAGA_RECOVERING_TIMEOUT_SECONDS` | 120 / 5 / 900 | saga timers |
| `PAYSAVE_SIMULATED_RETRY_SUCCESS_RATE` | 1.0 | `1.0` = deterministic demo recovery; blank = paysave's real 0.55/0.70 curve |
| `RETRY_BACKOFF_MINUTES` | 0,0 | paysave retry back-off; `5,30` is the real schedule |
| `DETECTION_FIXED_DELAY_MS` | 3000 | how often paysave scans for new failures (15000 in prod) |
| `BANK_RECOVERY_AUTO_SETTLE` | true | on a recovery re-charge, book a synthetic top-up so it clears (demo); `false` = it fails again if the account is still short |

---

## 11. Where things live

```
HOW-TO-RUN.md                 ← this file
README.md                     overview
ARCHITECTURE.md               full design: service boundaries, event schema, saga,
                              polyglot rationale, diagrams, Boot-4 notes, verification (§15–16)
SIMULATED-VS-REAL.md          what's real vs simulated
docker-compose.yml            the whole stack
run.ps1 · run.sh · Makefile   up / core / seed / qa / down / logs / ps
.env.example                  every config knob (copy to .env)
events/                       JSON Schema for every Kafka event (the contract)
infra/
  mysql/                      legacy bank schema + sample data (runs on MySQL first boot)
  kafka/create-topics.sh      topic creation
  redis/token_bucket.lua      the rate-limiter script
  qa/e2e.mjs · loadtest.mjs   the live-stack test suites
  observability/              prometheus.yml, grafana datasource (opt-in profile)
ecommerce-service/            NEW — Spring Boot 4 + Postgres (catalog, cart, checkout, saga)
bank-payment-service/         NEW — Spring Boot 4 + MySQL (the bank: idempotent debits + ledger,
                              account management REST + Bank Console at /console)
ecommerce-storefront/         NEW — React + Vite + Three.js (GLASSBOX)
bank-management-system/       UNCHANGED — the Java Swing desktop app
paysave/                      EXISTING — backend has a new com.paysave.kafka package only
reports/                      Bug Report + Engineering Deep-Dive (PDFs + source HTML)
```

---

## 12. Fastest possible restart, next time

```powershell
# Docker Desktop running, then:
cd "C:\Users\My PC\ultimate_e_commerece"
.\run.ps1 up          # ~1–2 min (images already built, data volumes intact)
```
Open http://localhost:5174 and http://localhost:8081.
