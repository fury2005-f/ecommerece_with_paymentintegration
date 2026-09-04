#!/usr/bin/env node
/**
 * Load / correctness test for the critical path: POST /api/checkout.
 *
 *  Part A — rate limiter: fire N concurrent checkouts from ONE client id with DISTINCT
 *           idempotency keys. The token bucket (capacity RL_CHECKOUT_CAPACITY, refill
 *           1 / RL_CHECKOUT_REFILL_PERIOD_MS) must let a burst through and 429 the rest.
 *
 *  Part B — idempotency: fire M concurrent checkouts with the SAME idempotency key.
 *           Exactly ONE order must be created; every response must carry that same orderId.
 *
 *   node infra/qa/loadtest.mjs [N] [M]
 */

const ECOMMERCE = process.env.ECOMMERCE ?? 'http://localhost:8082'
const SKU = process.env.SKU ?? 'ELEC-PWRB-07'
const N = Number(process.argv[2] ?? 40)
const M = Number(process.argv[3] ?? 25)

let failures = 0
const ok = (m) => console.log(`  \x1b[32m✓\x1b[0m ${m}`)
const bad = (m) => { failures++; console.log(`  \x1b[31m✗ ${m}\x1b[0m`) }

async function checkout(key, clientId) {
  const t0 = performance.now()
  const res = await fetch(`${ECOMMERCE}/api/checkout`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key, 'X-Customer-Id': clientId },
    body: JSON.stringify({ items: [{ sku: SKU, qty: 1 }], customerId: clientId, bankAccountId: 'A0001' }),
  })
  let body = null
  try { body = await res.json() } catch { /* 429 has no json body */ }
  return { status: res.status, orderId: body?.orderId, ms: performance.now() - t0 }
}

async function partA() {
  console.log(`\n▶ Part A — rate limiter: ${N} concurrent checkouts, one client, distinct keys`)
  const results = await Promise.all(
    Array.from({ length: N }, (_, i) => checkout(`load-A-${Date.now()}-${i}`, 'load-client-A')),
  )
  const accepted = results.filter((r) => r.status === 202).length
  const limited = results.filter((r) => r.status === 429).length
  const other = results.filter((r) => r.status !== 202 && r.status !== 429)
  const p95 = results.map((r) => r.ms).sort((a, b) => a - b)[Math.floor(results.length * 0.95)]

  console.log(`    ${accepted} × 202 · ${limited} × 429 · p95 ${p95.toFixed(0)}ms`)
  if (limited > 0) ok(`rate limiter engaged (${limited} requests got 429 + Retry-After)`)
  else bad('no 429s — the token bucket did not limit a burst of ' + N)
  if (accepted > 0 && accepted <= N) ok(`${accepted} requests passed the bucket`)
  if (other.length) bad(`${other.length} unexpected statuses: ${[...new Set(other.map((r) => r.status))].join(',')}`)
}

async function partB() {
  console.log(`\n▶ Part B — idempotency: ${M} concurrent checkouts, SAME key`)
  const key = `load-B-${Date.now()}`
  const results = await Promise.all(
    Array.from({ length: M }, () => checkout(key, 'load-client-B')),
  )
  const ids = new Set(results.filter((r) => r.orderId).map((r) => r.orderId))
  const accepted = results.filter((r) => r.status === 202).length
  console.log(`    ${accepted} × 202 · distinct orderIds returned: ${ids.size} → ${[...ids].join(', ') || '(none)'}`)
  if (ids.size === 1) ok('exactly one order created despite ' + M + ' concurrent identical requests')
  else bad(`expected 1 distinct orderId, got ${ids.size}`)

  // confirm the server really only has one order for that key: replay once more, same id.
  // load-client-B just spent its whole bucket, so tolerate 429s while it refills.
  let replay
  for (let i = 0; i < 12; i++) {
    replay = await checkout(key, 'load-client-B')
    if (replay.status === 202) break
    await new Promise((r) => setTimeout(r, 3000))
  }
  if (replay.status === 202 && ids.has(replay.orderId)) ok('a later replay returns the same orderId (stored response)')
  else bad(`replay gave status ${replay.status} orderId ${replay.orderId}`)
}

async function main() {
  await fetch(`${ECOMMERCE}/api/dev/seed`, { method: 'POST' }).catch(() => {})
  await partA()
  // let the bucket refill a little so Part B isn't starved
  await new Promise((r) => setTimeout(r, 12000))
  await partB()
  console.log(`\n${failures === 0 ? '\x1b[32mLOAD TEST PASSED\x1b[0m' : `\x1b[31m${failures} CHECK(S) FAILED\x1b[0m`}`)
  process.exit(failures === 0 ? 0 : 1)
}

main().catch((e) => { console.error(e); process.exit(1) })
