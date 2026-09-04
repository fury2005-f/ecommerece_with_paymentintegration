#!/usr/bin/env node
/**
 * End-to-end check across all three services. Drives the three demo scenarios through
 * the real Kafka event flow and asserts the terminal state + that the expected event
 * types actually crossed the bus for each order.
 *
 *   node infra/qa/e2e.mjs                 # against localhost:8082 / :8083 / :8081
 *   ECOMMERCE=http://host:8082 node infra/qa/e2e.mjs
 *
 * Exit 0 = all scenarios passed.
 */

const ECOMMERCE = process.env.ECOMMERCE ?? 'http://localhost:8082'
const BANK = process.env.BANK ?? 'http://localhost:8083'
const PAYSAVE = process.env.PAYSAVE ?? 'http://localhost:8081'
const SKU = process.env.SKU ?? 'ELEC-SPKR-02'

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
let failures = 0
const log = (...a) => console.log(...a)
const ok = (m) => log(`  \x1b[32m✓\x1b[0m ${m}`)
const bad = (m) => { failures++; log(`  \x1b[31m✗ ${m}\x1b[0m`) }

async function j(url, init) {
  const res = await fetch(url, init)
  const text = await res.text()
  let body
  try { body = text ? JSON.parse(text) : null } catch { body = text }
  let setCookie = []
  try { setCookie = res.headers.getSetCookie() } catch { const h = res.headers.get('set-cookie'); if (h) setCookie = [h] }
  return { status: res.status, body, setCookie }
}

/** Sign up a fresh user; returns { user, cookie } where cookie is the `sid=…` header value. */
async function signupSession(tag) {
  const email = `qa+${tag}-${Date.now()}@example.com`
  const res = await j(`${ECOMMERCE}/api/auth/signup`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password: 'qa-password-123', displayName: tag }),
  })
  if (res.status !== 200 || !res.body?.id) {
    throw new Error(`signup expected 200, got ${res.status}: ${JSON.stringify(res.body)}`)
  }
  const sid = (res.setCookie.find((c) => c.startsWith('sid=')) ?? '').split(';')[0]
  if (!sid) throw new Error('signup did not set a sid cookie')
  return { user: res.body, email, cookie: sid }
}

async function waitForHealth() {
  log('· waiting for services to be reachable…')
  for (let i = 0; i < 60; i++) {
    const checks = await Promise.allSettled([
      fetch(`${ECOMMERCE}/actuator/health`),
      fetch(`${BANK}/actuator/health`),
      fetch(`${PAYSAVE}/actuator/health`),
    ])
    if (checks.every((c) => c.status === 'fulfilled' && c.value.ok)) return ok('all three services healthy')
    await sleep(2000)
  }
  bad('services never became healthy')
  process.exit(1)
}

async function seed() {
  log('· seeding…')
  await j(`${ECOMMERCE}/api/dev/seed`, { method: 'POST' })
  await j(`${BANK}/dev/seed`, { method: 'POST' })
  ok('catalogue + demo bank accounts seeded')
}

/** Open a real account via the bank's account-management API, then top it up with a deposit. */
async function openFundedAccount({ name, openingPaise, depositPaise, key }) {
  const created = await j(`${BANK}/accounts`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': `${key}-open` },
    body: JSON.stringify({ customerName: name, accountType: 'Current', openingBalancePaise: openingPaise }),
  })
  if (![200, 201].includes(created.status) || !created.body?.accountId) {
    throw new Error(`account open expected 201, got ${created.status}: ${JSON.stringify(created.body)}`)
  }
  const accountId = created.body.accountId
  if (depositPaise > 0) {
    const dep = await j(`${BANK}/accounts/${accountId}/deposit`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Idempotency-Key': `${key}-dep` },
      body: JSON.stringify({ amountPaise: depositPaise, note: 'qa top-up' }),
    })
    if (dep.status !== 200) throw new Error(`deposit expected 200, got ${dep.status}: ${JSON.stringify(dep.body)}`)
  }
  const { body } = await j(`${BANK}/accounts/${accountId}`)
  return { accountId, balancePaise: body?.balancePaise ?? 0, ledger: body?.recentLedger ?? [] }
}

/** Place an order and return { orderId, traceId }. Pass `cookie` to check out as a signed-in user. */
async function checkout({ account, forceFailure, key, cookie }) {
  const headers = { 'Content-Type': 'application/json', 'Idempotency-Key': key }
  if (cookie) headers.Cookie = cookie
  const res = await j(`${ECOMMERCE}/api/checkout`, {
    method: 'POST',
    headers,
    body: JSON.stringify({
      items: [{ sku: SKU, qty: 1 }],
      customerId: 'qa-' + key.slice(0, 6),
      bankAccountId: account,
      forceFailure: forceFailure ?? null,
    }),
  })
  if (res.status !== 202) throw new Error(`checkout expected 202, got ${res.status}: ${JSON.stringify(res.body)}`)
  return res.body
}

async function pollOrder(orderId, { until, timeoutMs = 45000, cookie } = {}) {
  const init = cookie ? { headers: { Cookie: cookie } } : undefined
  const start = Date.now()
  let last
  while (Date.now() - start < timeoutMs) {
    const { body } = await j(`${ECOMMERCE}/api/orders/${orderId}`, init)
    last = body
    if (until(body)) return body
    await sleep(1200)
  }
  return last
}

async function timelineEntries(orderId, cookie) {
  const { body } = await j(`${ECOMMERCE}/api/orders/${orderId}/timeline`,
    cookie ? { headers: { Cookie: cookie } } : undefined)
  return Array.isArray(body) ? body : []
}

async function timelineTypes(orderId, cookie) {
  return new Set((await timelineEntries(orderId, cookie)).map((e) => e.eventType))
}

/** The order status can flip a beat before the timeline rows land — poll it. */
async function assertEventFlow(orderId, expected, label, { tries = 12, gapMs = 1000, cookie } = {}) {
  let types = new Set()
  for (let i = 0; i < tries; i++) {
    types = await timelineTypes(orderId, cookie)
    if (expected.every((t) => types.has(t))) { ok(`${label}: saw ${expected.join(', ')}`); return }
    await sleep(gapMs)
  }
  const missing = expected.filter((t) => !types.has(t))
  bad(`${label}: missing ${missing.join(', ')} (saw ${[...types].join(', ') || 'nothing'})`)
}

async function scenarioHappyPath() {
  log('\n▶ Scenario 1 — happy path (funded account A0001)')
  const { orderId } = await checkout({ account: 'A0001', key: 'qa-happy-' + Date.now() })
  const order = await pollOrder(orderId, { until: (o) => ['FULFILLED', 'CANCELLED'].includes(o.status) })
  order.status === 'FULFILLED' ? ok(`order ${orderId} → FULFILLED`) : bad(`order ${orderId} ended ${order?.status}`)
  await assertEventFlow(orderId,
    ['OrderCreated', 'InventoryReserved', 'PaymentRequested', 'PaymentSucceeded', 'OrderConfirmed', 'OrderFulfilled'],
    'event flow')
}

async function scenarioRecoverThenConfirm() {
  log('\n▶ Scenario 2 — gateway_timeout → paysave AUTO_RETRY recovers → re-charge clears')
  // gateway_timeout routes to paysave's AUTO_RETRY bucket; with
  // PAYSAVE_SIMULATED_RETRY_SUCCESS_RATE=1.0 (set in compose) that retry deterministically
  // succeeds, so the FailureEvent reaches RECOVERED and PaymentRecovered is emitted.
  const { orderId } = await checkout({ account: 'A0001', forceFailure: 'gateway_timeout', key: 'qa-recover-' + Date.now() })
  const recovering = await pollOrder(orderId, { until: (o) => o.status === 'RECOVERING' || ['CONFIRMED', 'FULFILLED', 'CANCELLED'].includes(o.status), timeoutMs: 30000 })
  recovering.status === 'RECOVERING'
    ? ok(`order ${orderId} entered RECOVERING (inventory held, not released)`)
    : log(`    (order moved straight to ${recovering.status} — recovery was fast)`)
  const done = await pollOrder(orderId, { until: (o) => ['CONFIRMED', 'FULFILLED', 'CANCELLED'].includes(o.status), timeoutMs: 120000 })
  ;['CONFIRMED', 'FULFILLED'].includes(done.status)
    ? ok(`order ${orderId} → ${done.status} after recovery (payment attempt ${done.paymentAttempt})`)
    : bad(`order ${orderId} ended ${done?.status} — expected CONFIRMED/FULFILLED`)
  await assertEventFlow(orderId,
    ['OrderCreated', 'PaymentRequested', 'PaymentFailed', 'PaymentRecovered', 'PaymentSucceeded', 'OrderConfirmed'],
    'event flow')
}

async function scenarioRecoverThenCancel() {
  log('\n▶ Scenario 3 — forced risk_block → paysave never retries → order cancels')
  const { orderId } = await checkout({ account: 'A0001', forceFailure: 'risk_block', key: 'qa-riskblock-' + Date.now() })
  const done = await pollOrder(orderId, { until: (o) => ['CANCELLED', 'FULFILLED', 'CONFIRMED'].includes(o.status), timeoutMs: 90000 })
  done.status === 'CANCELLED' ? ok(`order ${orderId} → CANCELLED`) : bad(`order ${orderId} ended ${done?.status} — expected CANCELLED`)
  await assertEventFlow(orderId,
    ['OrderCreated', 'PaymentRequested', 'PaymentFailed', 'PaymentRecoveryFailed', 'InventoryReleased', 'OrderCancelled'],
    'event flow')
}

async function assertLedger() {
  log('\n▶ Bank ledger sanity')
  const { body } = await j(`${BANK}/accounts/A0001`)
  typeof body?.balancePaise === 'number' ? ok(`A0001 balance readable (${body.balancePaise}p) with ${body.recentLedger?.length ?? 0} ledger rows`)
    : bad('could not read A0001 ledger')
}

async function scenarioRealAccount() {
  log('\n▶ Scenario 4 — real account: open + deposit via the bank API, then check out against it')
  const key = 'qa-realacct-' + Date.now()
  const acct = await openFundedAccount({ name: 'QA Shopper', openingPaise: 10000, depositPaise: 500000, key })
  const channels = new Set(acct.ledger.map((e) => e.channel))
  channels.has('OPENING') && channels.has('DEPOSIT')
    ? ok(`opened ${acct.accountId} → balance ${acct.balancePaise}p (OPENING + DEPOSIT ledger rows present)`)
    : bad(`ledger for ${acct.accountId} missing OPENING/DEPOSIT (saw ${[...channels].join(', ') || 'nothing'})`)

  const preview = await j(`${ECOMMERCE}/api/checkout/account-preview?accountId=${acct.accountId}`)
  preview.body?.found === true
    ? ok(`checkout account-preview resolves ${acct.accountId} (${preview.body.holderName})`)
    : bad(`account-preview did not confirm ${acct.accountId}: ${JSON.stringify(preview.body)}`)

  const { orderId } = await checkout({ account: acct.accountId, key })
  const order = await pollOrder(orderId, { until: (o) => ['FULFILLED', 'CANCELLED'].includes(o.status) })
  order.status === 'FULFILLED' ? ok(`order ${orderId} → FULFILLED against real account ${acct.accountId}`)
    : bad(`order ${orderId} ended ${order?.status} — expected FULFILLED`)
  await assertEventFlow(orderId,
    ['OrderCreated', 'InventoryReserved', 'PaymentRequested', 'PaymentSucceeded', 'OrderConfirmed', 'OrderFulfilled'],
    'event flow')

  const after = await j(`${BANK}/accounts/${acct.accountId}`)
  const debited = acct.balancePaise - (after.body?.balancePaise ?? 0)
  debited === order.totalPaise
    ? ok(`real balance moved: ${acct.balancePaise}p → ${after.body.balancePaise}p (−${debited}p == order total)`)
    : bad(`balance delta ${debited}p != order total ${order.totalPaise}p`)
}

async function scenarioBogusAccount() {
  log('\n▶ Scenario 5 — nonexistent account → PaymentFailed(account_not_found) → recovery pipeline → cancel')
  // No checkout-time rejection and no new paysave bucket: the failure rides the SAME
  // payment-events path. paysave classifies it into its existing BAD_REQUEST bucket
  // (link-only — never AUTO_RETRY; a retry on a nonexistent account can't succeed and no
  // retry cycle is burned). With no human to click the link, the order reaches a terminal
  // OrderCancelled via the saga's RECOVERING timeout (SAGA_RECOVERING_TIMEOUT_SECONDS).
  const { orderId } = await checkout({ account: 'A9999NONE', key: 'qa-bogus-' + Date.now() })

  const recovering = await pollOrder(orderId,
    { until: (o) => ['RECOVERING', 'CANCELLED'].includes(o.status), timeoutMs: 30000 })
  ;['RECOVERING', 'CANCELLED'].includes(recovering.status)
    ? ok(`order ${orderId} → ${recovering.status} (bad account did not confirm; inventory held)`)
    : bad(`order ${orderId} is ${recovering.status} — expected RECOVERING/CANCELLED`)

  const tl1 = await timelineEntries(orderId)
  const failed = tl1.find((e) => e.eventType === 'PaymentFailed')
  failed && String(failed.summary ?? '').includes('account_not_found')
    ? ok('PaymentFailed carried reasonCode=account_not_found')
    : bad(`PaymentFailed missing/!account_not_found — summary was ${JSON.stringify(failed?.summary)}`)

  // The thing that must NOT happen: a wasted retry against an account that can't exist.
  // (The timeline journals each event twice — an OUT row on enqueue, an IN row when the
  // saga consumes it back — so count distinct payment *attempts*, not rows.)
  await sleep(20000)
  const tl2 = await timelineEntries(orderId)
  const attempts = new Set(
    tl2.filter((e) => e.eventType === 'PaymentRequested')
      .map((e) => { try { return JSON.parse(e.summary).attempt } catch { return null } }))
  const succeeded = tl2.some((e) => e.eventType === 'PaymentSucceeded')
  attempts.size === 1 && attempts.has(1) && !succeeded
    ? ok(`no wasted retry: one payment attempt only (${[...attempts].join(',')}), no PaymentSucceeded`)
    : bad(`expected exactly attempt 1 and no success — saw attempts {${[...attempts].join(',')}}, succeeded=${succeeded}`)

  const done = await pollOrder(orderId, { until: (o) => ['CANCELLED', 'CONFIRMED', 'FULFILLED'].includes(o.status), timeoutMs: 180000 })
  done.status === 'CANCELLED' ? ok(`order ${orderId} → CANCELLED (recovery could not settle a nonexistent account)`)
    : bad(`order ${orderId} ended ${done?.status} — expected CANCELLED`)
  await assertEventFlow(orderId,
    ['OrderCreated', 'PaymentRequested', 'PaymentFailed', 'InventoryReleased', 'OrderCancelled'],
    'event flow')
}

async function scenarioAccountReturnRefund() {
  log('\n▶ Scenario 6 — signup → logged-in checkout → order history → return → refund to bank')
  const key = 'qa-return-' + Date.now()
  const alice = await signupSession('alice')
  const acct = await openFundedAccount({ name: 'Alice QA', openingPaise: 800000, depositPaise: 0, key })
  const before = (await j(`${BANK}/accounts/${acct.accountId}`)).body?.balancePaise ?? 0

  const { orderId } = await checkout({ account: acct.accountId, key, cookie: alice.cookie })
  const order = await pollOrder(orderId, { until: (o) => ['FULFILLED', 'CANCELLED'].includes(o.status), cookie: alice.cookie })
  order.status === 'FULFILLED'
    ? ok(`order ${orderId} → FULFILLED (paid from ${acct.accountId})`)
    : bad(`order ${orderId} ended ${order?.status} — expected FULFILLED`)

  // history is scoped to the account
  const mine = await j(`${ECOMMERCE}/api/orders`, { headers: { Cookie: alice.cookie } })
  Array.isArray(mine.body) && mine.body.some((o) => o.id === orderId)
    ? ok(`GET /api/orders (Alice) lists ${orderId}`)
    : bad(`Alice's order history did not contain ${orderId}: ${JSON.stringify(mine.body)}`)

  // unauthenticated cancel is rejected
  const anon = await j(`${ECOMMERCE}/api/orders/${orderId}/cancel`, { method: 'POST' })
  anon.status === 401 ? ok('unauthenticated cancel → 401') : bad(`unauthenticated cancel got ${anon.status}, expected 401`)

  // a different account can't see or act on it
  const bob = await signupSession('bob')
  const bobList = await j(`${ECOMMERCE}/api/orders`, { headers: { Cookie: bob.cookie } })
  Array.isArray(bobList.body) && !bobList.body.some((o) => o.id === orderId)
    ? ok("Bob's order history does not contain Alice's order")
    : bad("Bob's history leaked Alice's order")
  const bobReturn = await j(`${ECOMMERCE}/api/orders/${orderId}/return`, { method: 'POST', headers: { Cookie: bob.cookie } })
  bobReturn.status === 404 ? ok("Bob returning Alice's order → 404") : bad(`Bob return got ${bobReturn.status}, expected 404`)

  // Alice returns it → refund flows back through the bus
  const ret = await j(`${ECOMMERCE}/api/orders/${orderId}/return`, { method: 'POST', headers: { Cookie: alice.cookie } })
  ret.status === 200 ? ok('Alice return accepted (202/200)') : bad(`Alice return got ${ret.status}: ${JSON.stringify(ret.body)}`)

  const done = await pollOrder(orderId, { until: (o) => ['RETURNED', 'CANCELLED', 'FULFILLED'].includes(o.status), timeoutMs: 60000, cookie: alice.cookie })
  done.status === 'RETURNED'
    ? ok(`order ${orderId} → RETURNED`)
    : bad(`order ${orderId} ended ${done?.status} — expected RETURNED`)
  done.refundedPaise === done.totalPaise && done.totalPaise > 0
    ? ok(`refunded_paise (${done.refundedPaise}) == order total`)
    : bad(`refunded_paise ${done?.refundedPaise} != total ${done?.totalPaise}`)

  const after = (await j(`${BANK}/accounts/${acct.accountId}`)).body?.balancePaise ?? -1
  after === before
    ? ok(`bank balance fully restored: ${before}p → debit → refund → ${after}p`)
    : bad(`bank balance not restored: before ${before}p, after ${after}p`)

  await assertEventFlow(orderId,
    ['OrderCreated', 'PaymentSucceeded', 'OrderFulfilled', 'RefundRequested', 'PaymentRefunded', 'OrderReturned'],
    'event flow', { cookie: alice.cookie })
}

async function main() {
  await waitForHealth()
  await seed()
  await sleep(1500)
  await scenarioHappyPath()
  await scenarioRecoverThenConfirm()
  await scenarioRecoverThenCancel()
  await scenarioRealAccount()
  await scenarioBogusAccount()
  await scenarioAccountReturnRefund()
  await assertLedger()
  log(`\n${failures === 0 ? '\x1b[32mALL SCENARIOS PASSED\x1b[0m' : `\x1b[31m${failures} CHECK(S) FAILED\x1b[0m`}`)
  process.exit(failures === 0 ? 0 : 1)
}

main().catch((e) => { console.error(e); process.exit(1) })
