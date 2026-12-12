import catalog from '../ecommerce-storefront/src/lib/preview.json' with { type: 'json' }

// Hosted student demo only. Each wallet owns its sample funds, cart and orders.
// A revision check commits all effects of one action together, including refunds.
const categories = ['Electronics', 'Home & Kitchen', 'Apparel', 'Outdoors', 'Books'].map((name, id) => ({
  id,
  name,
  slug: name.split(' ')[0].toLowerCase(),
}))
const products = catalog.map((p) => ({
  ...p,
  categoryId: categories.find((c) => c.slug === p.slug).id,
  active: true,
  available: 25,
  reserved: 0,
  stockStatus: 'in_stock',
}))
const samples = { A0001: 5000000, A0002: 15000 }
const token = () => crypto.randomUUID().replaceAll('-', '').toUpperCase()
const now = () => new Date().toISOString()
const cookie = (name, value) =>
  name + '=' + value + '; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=' + (value ? 2592000 : 0)
const json = (data, headers) => Response.json(data, { headers })
function requireThat(ok, message, status = 400) {
  if (!ok) throw Response.json({ message }, { status })
}
function validMoney(amount, minimum = 1) {
  requireThat(Number.isSafeInteger(amount) && amount >= minimum && amount <= 50000000, 'Check the amount.')
}
function view(w) {
  return {
    accountId: w.accountId,
    holderName: w.name,
    accountType: w.type,
    balancePaise: w.balance,
    recentLedger: w.ledger.slice(0, 50),
  }
}
function profile(w) {
  return {
    id: w.accountId,
    displayName: w.name,
    email: w.accountId,
    defaultBankAccountId: w.accountId,
    hosted: true,
  }
}
function post(w, delta, note) {
  requireThat(w.balance + delta >= 0, 'Insufficient demo funds. Add money in Ultimate Bank and retry.', 409)
  w.balance += delta
  w.ledger.unshift({
    createdAt: now(),
    direction: delta > 0 ? 'CREDIT' : 'DEBIT',
    amountPaise: Math.abs(delta),
    note,
    status: 'POSTED',
  })
  w.ledger.length = Math.min(w.ledger.length, 100)
}
function cart(w) {
  const items = products
    .filter((p) => w.cart[p.sku])
    .map((p) => ({
      sku: p.sku,
      name: p.name,
      qty: w.cart[p.sku],
      available: p.available,
      unitPaise: p.pricePaise,
      lineTotalPaise: p.pricePaise * w.cart[p.sku],
    }))
  return { cartId: w.accountId, items, totalPaise: items.reduce((sum, i) => sum + i.lineTotalPaise, 0) }
}
function activity(order, eventType, lane, summary) {
  order.timeline.push({ eventType, lane, summary, direction: 'OUT', traceId: order.traceId, at: now() })
}
function checkout(w, body, key) {
  const previous = w.orders.find((o) => o.key === key)
  if (previous) return { orderId: previous.id, traceId: previous.traceId, status: previous.status }
  requireThat(body.bankAccountId === w.accountId, 'Use your connected bank account.')
  const { items, totalPaise } = cart(w)
  requireThat(items.length, 'Your cart is empty.')
  requireThat(w.orders.length < 150, 'Demo order limit reached. Open another demo account.')
  const id = 'ord_' + crypto.randomUUID()
  const order = {
    id,
    key,
    customerId: w.accountId,
    bankAccountId: w.accountId,
    items,
    totalPaise,
    refundedPaise: 0,
    currency: 'INR',
    status: 'FULFILLED',
    traceId: crypto.randomUUID(),
    createdAt: now(),
    updatedAt: now(),
    mine: true,
    currentAttempt: 1,
    paymentAttempt: 1,
    timeline: [],
    itemCount: items.reduce((sum, i) => sum + i.qty, 0),
    firstItemName: items[0].name,
  }
  requireThat(totalPaise <= 50000000, 'Demo purchase limit is Rs 5,00,000.')
  post(w, -totalPaise, 'Shop purchase ' + id.slice(4, 12))
  activity(order, 'OrderCreated', 'order', 'Order placed')
  activity(order, 'InventoryReserved', 'inventory', 'Demo items reserved')
  activity(order, 'PaymentSucceeded', 'payment', 'Demo balance debited')
  activity(order, 'OrderConfirmed', 'order', 'Payment confirmed')
  activity(order, 'OrderFulfilled', 'order', 'Simulated delivery complete')
  w.orders.unshift(order)
  w.cart = {}
  return { orderId: id, traceId: order.traceId, status: order.status }
}
function handle(w, path, method, body, url, key) {
  if (path === '/api/auth/me') {
    if (method === 'PUT') {
      requireThat(
        typeof body.displayName === 'string' && body.displayName.trim() && body.displayName.length <= 50,
        'Use a short nickname.',
      )
      w.name = body.displayName.trim()
    }
    return profile(w)
  }
  if (path === '/api/checkout/account-preview') {
    requireThat(url.searchParams.get('accountId') === w.accountId, 'Connect this account first.', 404)
    return { ...view(w), found: true }
  }
  if (path.startsWith('/accounts/')) {
    const [, , id, op] = path.split('/')
    requireThat(id === w.accountId || id === 'current', 'Connect this account first.', 404)
    if (method === 'GET' && !op) return view(w)
    requireThat(method === 'POST' && ['deposit', 'withdraw'].includes(op) && key, 'Invalid bank action.')
    if (w.keys.includes(key)) return { ...view(w), replayed: true }
    validMoney(body.amountPaise)
    post(w, op === 'deposit' ? body.amountPaise : -body.amountPaise, String(body.note || op).slice(0, 100))
    w.keys.unshift(key)
    w.keys = w.keys.slice(0, 100)
    return view(w)
  }
  if (path === '/api/cart') {
    if (method === 'DELETE') w.cart = {}
    return cart(w)
  }
  if (path === '/api/cart/items' || path.startsWith('/api/cart/items/')) {
    const sku = method === 'POST' ? body.sku : path.split('/').pop()
    const product = products.find((p) => p.sku === sku)
    requireThat(product && ['POST', 'PUT', 'DELETE'].includes(method), 'Invalid cart item.')
    if (method === 'DELETE') delete w.cart[sku]
    else {
      requireThat(Number.isInteger(body.qty) && body.qty > 0, 'Invalid quantity.')
      const qty = (method === 'POST' ? w.cart[sku] || 0 : 0) + body.qty
      requireThat(qty <= product.available, 'Quantity exceeds stock.')
      w.cart[sku] = qty
    }
    return cart(w)
  }
  if (path === '/api/checkout' && method === 'POST') {
    requireThat(key, 'Missing checkout key.')
    return checkout(w, body, key)
  }
  if (path === '/api/orders') return w.orders.map(({ timeline, items, key, ...summary }) => summary)
  if (path === '/api/events/recent')
    return w.orders
      .slice(0, 20)
      .flatMap((o) => o.timeline.map((e) => ({ ...e, orderId: o.id, occurredAt: e.at })))
  if (path.startsWith('/api/orders/')) {
    const [, , , id, op] = path.split('/')
    const o = w.orders.find((o) => o.id === id)
    requireThat(o, 'Order not found.', 404)
    if (method === 'GET') return op === 'timeline' ? o.timeline : o
    requireThat(method === 'POST' && op === 'return', 'Invalid order action.')
    if (o.status === 'FULFILLED') {
      post(w, o.totalPaise, 'Refund ' + id.slice(4, 12))
      o.refundedPaise = o.totalPaise
      o.status = 'RETURNED'
      o.updatedAt = now()
      activity(o, 'RefundCompleted', 'payment', 'Demo funds returned')
      activity(o, 'OrderReturned', 'order', 'Return complete')
    }
    return o
  }
  requireThat(false, 'Unknown route.', 404)
}

let initialized
async function api(req, db, url) {
  const path = url.pathname,
    method = req.method
  requireThat(['GET', 'POST', 'PUT', 'DELETE'].includes(method), 'Unsupported method.', 405)
  if (method !== 'GET') {
    requireThat(
      req.headers.get('Origin') === url.origin &&
        req.headers.get('Content-Type')?.startsWith('application/json'),
      'Same-origin JSON required.',
      403,
    )
  }
  if (path === '/api/categories') return json(categories)
  if (path === '/api/products') {
    const slug = url.searchParams.get('category')
    const content = products.filter((p) => !slug || p.slug === slug)
    return json({ content, totalElements: content.length, page: 0, totalPages: 1, size: content.length })
  }
  if (path.startsWith('/api/products/')) {
    const product = products.find((p) => p.sku === path.split('/').pop())
    requireThat(product, 'Unknown product.', 404)
    return json(product)
  }
  if (path === '/api/auth/logout' && method === 'POST')
    return json(null, { 'Set-Cookie': cookie('wallet', '') })
  const cookies = Object.fromEntries((req.headers.get('Cookie') || '').split(/; */).map((s) => s.split('=')))
  let id = cookies.wallet
  const connect = path === '/accounts/connect' && method === 'POST'
  const create = path === '/accounts' && method === 'POST'
  if (!id && !connect && !create && path === '/api/auth/me') return json(null)
  if (!id && !connect && !create && path === '/api/cart' && method === 'GET')
    return json({ items: [], totalPaise: 0 })
  requireThat(Number(req.headers.get('content-length') || 0) <= 4096, 'Request too large.', 413)
  const raw = req.body ? await req.text() : ''
  requireThat(raw.length < 4096, 'Request too large.', 413)
  let body
  try {
    body = JSON.parse(raw || '{}')
  } catch {
    requireThat(false, 'Invalid JSON.')
  }
  requireThat(body && typeof body === 'object', 'Invalid request.')
  const headers = new Headers()
  const code = String(body.code || '')
    .toUpperCase()
    .replace(/[\s-]/g, '')
  const sample = connect && Object.hasOwn(samples, code)
  if (create) id = token()
  if (connect) id = sample ? cookies['demo' + code] || token() : code
  requireThat(/^[0-9A-F]{32}$/.test(id || ''), 'Enter a valid demo account or access code.', 401)
  initialized ??= db
    .prepare(
      'CREATE TABLE IF NOT EXISTS wallets (id TEXT PRIMARY KEY, revision INTEGER NOT NULL, data TEXT NOT NULL)',
    )
    .run()
    .catch((err) => {
      initialized = undefined
      throw err
    })
  await initialized
  const row = await db.prepare('SELECT revision,data FROM wallets WHERE id=?').bind(id).first()
  if (create || (sample && !row)) {
    const name = sample ? 'Demo ' + code : String(body.customerName || '').trim()
    requireThat(name.length > 0 && name.length <= 50, 'Enter a nickname of up to 50 characters.')
    const opening = sample ? samples[code] : (body.openingBalancePaise ?? 0)
    validMoney(opening, 0)
    const w = {
      accountId: sample ? code : 'A' + id.slice(-8),
      name,
      type: ['Current', 'Saving', 'Fix'].includes(body.accountType) ? body.accountType : 'Saving',
      balance: 0,
      cart: {},
      ledger: [],
      orders: [],
      keys: [],
    }
    if (opening) post(w, opening, 'Opening balance')
    await db.prepare('INSERT INTO wallets VALUES (?,0,?)').bind(id, JSON.stringify(w)).run()
    headers.append('Set-Cookie', cookie('wallet', id))
    if (sample) headers.append('Set-Cookie', cookie('demo' + code, id))
    return json({ ...view(w), accessCode: create ? id : undefined }, headers)
  }
  requireThat(row, 'Account not found. Check your access code.', 404)
  const w = JSON.parse(row.data)
  if (connect) return json(view(w), { 'Set-Cookie': cookie('wallet', id) })
  const key = req.headers.get('Idempotency-Key') || ''
  requireThat(key.length <= 80, 'Invalid request key.')
  const result = handle(w, path, method, body, url, key)
  if (method !== 'GET') {
    const updated = await db
      .prepare('UPDATE wallets SET data=?,revision=revision+1 WHERE id=? AND revision=?')
      .bind(JSON.stringify(w), id, row.revision)
      .run()
    requireThat(updated.meta.changes === 1, 'Your account changed. Refresh and try again.', 409)
  }
  return json(result)
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url)
    if (!/^\/(api|accounts)(\/|$)/.test(url.pathname)) return env.ASSETS.fetch(req)
    let response
    try {
      response = await api(req, env.DB, url)
    } catch (err) {
      if (err instanceof Response) response = err
      else {
        console.error('Demo database error', err.name)
        response = Response.json({ message: 'Demo service unavailable. Please retry.' }, { status: 503 })
      }
    }
    response.headers.set('Cache-Control', 'private, no-store')
    return response
  },
}
