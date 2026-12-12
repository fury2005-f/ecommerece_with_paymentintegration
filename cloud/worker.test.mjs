// node --test cloud/worker.test.mjs (Node 22.13+)
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { DatabaseSync } from 'node:sqlite'
import worker from './worker.mjs'

const db = new DatabaseSync(':memory:')
const DB = {
  prepare(sql) {
    const statement = db.prepare(sql)
    const bind = (...args) => ({
      first: () => statement.get(...args),
      run: async () => ({ meta: statement.run(...args) }),
    })
    return { ...bind(), bind }
  },
}
function browser() {
  let cookie = ''
  return async (path, body, key = crypto.randomUUID(), status = 200) => {
    const origin = 'https://example.test'
    const request = new Request(origin + path, {
      method: body ? 'POST' : 'GET',
      headers: { origin, cookie, 'content-type': 'application/json', 'idempotency-key': key },
      body: JSON.stringify(body),
    })
    const response = await worker.fetch(request, { DB })
    const data = await response.json()
    assert.equal(response.status, status, path + ' ' + (data?.message || ''))
    if (response.headers.has('set-cookie')) cookie = response.headers.get('set-cookie').split(';')[0]
    return data
  }
}
test('private demo accounts persist, reject cross-account reads and prevent duplicate charges', async () => {
  const first = browser(),
    second = browser()
  const { accountId, accessCode } = await first('/accounts', {
    customerName: 'Test',
    openingBalancePaise: 200,
  })
  await second('/accounts/' + accountId, undefined, undefined, 401)
  await second('/accounts/connect', { code: accountId }, undefined, 401)
  await second('/accounts/connect', { code: accessCode })
  const deposit = '/accounts/' + accountId + '/deposit'
  await first(deposit, { amountPaise: 900000 }, 'deposit')
  assert.equal((await second(deposit, { amountPaise: 900000 }, 'deposit')).balancePaise, 900200)
  await first('/accounts/' + accountId + '/withdraw', { amountPaise: 900201 }, undefined, 409)
  await first('/api/cart/items', { sku: 'ELEC-HDPH-01', qty: 1, pricePaise: 1 })
  const pay = () => first('/api/checkout', { bankAccountId: accountId }, 'pay')
  const order = await pay()
  assert.deepEqual(await pay(), order)
  assert.equal((await second('/accounts/current')).balancePaise, 100300)
  assert.equal((await first('/api/cart')).totalPaise, 0)
  for (let i = 0; i < 2; i++) await first('/api/orders/' + order.orderId + '/return', {})
  assert.equal((await first('/accounts/current')).balancePaise, 900200)
  assert.equal((await first('/api/orders'))[0].status, 'RETURNED')
})
test('sample accounts are isolated and failed checkout keeps the cart', async () => {
  const a = browser(),
    b = browser()
  for (const request of [a, b]) await request('/accounts/connect', { code: 'A0002' })
  await a('/accounts/A0002/deposit', { amountPaise: 500 })
  assert.equal((await b('/accounts/current')).balancePaise, 15000)
  await a('/api/cart/items', { sku: 'ELEC-HDPH-01', qty: 1 })
  await a('/api/checkout', { bankAccountId: 'A0002' }, undefined, 409)
  assert.equal((await a('/api/cart')).totalPaise, 799900)
  assert.equal((await a('/accounts/current')).balancePaise, 15500)
})
