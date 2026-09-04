# Event contract — `events/`

The **shared contract** between `ecommerce-service`, `bank-payment-service` and
`paysave-backend`. Every message on every Kafka topic MUST validate against
`envelope.schema.json` **and** the matching per-topic schema here.

This directory is written **before** any producer/consumer code and is the reference all
build agents work against. Changing a schema is a breaking change — bump `version` in the
envelope and update every consumer.

## Topics

| Topic | Schema | Key | Producers | Consumers |
|---|---|---|---|---|
| `order-events` | `order-events.schema.json` | `orderId` | ecommerce-service | ecommerce-service (saga), observability SSE |
| `inventory-events` | `inventory-events.schema.json` | `orderId` | ecommerce-service | ecommerce-service (saga), observability |
| `payment-events` | `payment-events.schema.json` | `orderId` | ecommerce-service (`PaymentRequested`, `RefundRequested`), bank-payment-service (`PaymentSucceeded`, `PaymentFailed`, `PaymentRefunded`) | paysave-backend (`PaymentFailed` only), ecommerce-service (saga), bank-payment-service (`PaymentRequested`, `RefundRequested`), observability |
| `recovery-events` | `recovery-events.schema.json` | `orderId` | paysave-backend | ecommerce-service (saga), observability |
| `<topic>.DLT` | (envelope only) | — | Kafka `DeadLetterPublishingRecoverer` | observability |

## Rules

- **All monetary amounts are integer paise** (`amountPaise`, `totalPaise`, `unitPaise`),
  `long`. Never floats. `currency` is always `"INR"`.
- **Kafka message key = `orderId`** for every topic, so all events for one order are
  ordered on one partition.
- **`eventId`** is the consumer dedupe key (`SET NX processed:{eventId}` in Redis).
- **`traceId`** is minted once per checkout attempt by `ecommerce-service` and copied
  onto every downstream event so one order's whole story shares an id.
- Producers set `producer` to their service name: `ecommerce-service` |
  `bank-payment-service` | `paysave-backend`.
- Consumers must tolerate **unknown future fields** (don't use strict/`additionalProperties:false`
  deserialization on the payload) and **at-least-once redelivery** (idempotent handlers).
- `occurredAt` is ISO-8601 UTC with millis, e.g. `2026-09-03T10:15:30.120Z`.

## `reasonCode` vocabulary (on `PaymentFailed`)

Deliberately the same words paysave's `RootCauseClassifier` already maps, so paysave needs
zero new rules:

| `reasonCode` | Meaning | paysave bucket |
|---|---|---|
| `insufficient_funds` | demo bank account balance < amount | `INSUFFICIENT_FUNDS` |
| `account_not_found` | no such `bankAccountId` | `BAD_REQUEST` (→ fresh link) |
| `limit_exceeded` | per-txn / daily cap hit | `BANK_DECLINED` |
| `gateway_timeout` | simulated transient rail failure | `GATEWAY_TIMEOUT` (→ auto-retry) |
| `risk_block` | simulated fraud hold | `RISK_BLOCK` (never retried) |

## Cancel / return → refund flow

An owner cancels or returns their order (`POST /api/orders/{id}/cancel` | `/return`,
authenticated). `ecommerce-service` moves the order to a `CANCELLING`/`RETURNING` holding
state and emits **one** `RefundRequested` on `payment-events`. `bank-payment-service` looks
up the order's real successful `DEBIT` and credits it back — idempotent on
`refundKey = "{orderId}:refund"`, in the same MySQL tx as the ledger CREDIT row
(`channel = REFUND`). A **synthetic recovery-settlement credit** (from `auto-settle`) is
never refunded — only the customer's real debit. The bank replies with `PaymentRefunded`
(`refunded:false` if the order never had a debit). The saga finalizes on that: restock any
still-held/committed inventory (`InventoryReleased`), set `orders.refunded_paise`, go
terminal `CANCELLED`/`RETURNED`, emit `OrderCancelled` (`reason: user_cancelled`) /
`OrderReturned`. `paysave-backend` ignores all of this — it only consumes `PaymentFailed`.
