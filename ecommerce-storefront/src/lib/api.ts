import type {
  AccountPreview, Cart, Category, CheckoutResponse, Order, OrderSummary, Product, ProductList,
  StreamEvent, TimelineEntry, User,
} from './types'

const BASE = '/api'

async function req<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(BASE + path, {
    credentials: 'include',
    ...init,
    // headers last, so a caller's own headers (e.g. Idempotency-Key on /checkout) merge
    // with the JSON Content-Type instead of replacing it via the ...init spread.
    headers: { 'Content-Type': 'application/json', ...(init?.headers ?? {}) },
  })
  if (!res.ok) {
    let detail = ''
    try { detail = (await res.json())?.message ?? (await res.text()) } catch { /* ignore */ }
    const err = new Error(`${res.status} ${res.statusText}${detail ? ` — ${detail}` : ''}`) as Error & { status?: number }
    err.status = res.status
    throw err
  }
  if (res.status === 204) return undefined as T
  return res.json() as Promise<T>
}

export const api = {
  // catalog
  products: (opts: { category?: string; q?: string; page?: number; size?: number } = {}) => {
    const p = new URLSearchParams()
    if (opts.category) p.set('category', opts.category)
    if (opts.q) p.set('q', opts.q)
    p.set('page', String(opts.page ?? 0))
    p.set('size', String(opts.size ?? 24))
    return req<ProductList>(`/products?${p.toString()}`)
  },
  product: (sku: string) => req<Product>(`/products/${encodeURIComponent(sku)}`),
  categories: () => req<Category[]>(`/categories`),

  // cart
  cart: () => req<Cart>(`/cart`),
  addToCart: (sku: string, qty = 1) =>
    req<Cart>(`/cart/items`, { method: 'POST', body: JSON.stringify({ sku, qty }) }),
  setQty: (sku: string, qty: number) =>
    req<Cart>(`/cart/items/${encodeURIComponent(sku)}`, { method: 'PUT', body: JSON.stringify({ qty }) }),
  removeFromCart: (sku: string) =>
    req<Cart>(`/cart/items/${encodeURIComponent(sku)}`, { method: 'DELETE' }),
  clearCart: () => req<Cart>(`/cart`, { method: 'DELETE' }),

  // checkout
  accountPreview: (accountId: string) =>
    req<AccountPreview>(`/checkout/account-preview?accountId=${encodeURIComponent(accountId)}`),
  checkout: (
    payload: { items?: { sku: string; qty: number }[]; customerId: string; bankAccountId: string; forceFailure?: string | null },
    idempotencyKey: string,
  ) =>
    req<CheckoutResponse>(`/checkout`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify(payload),
    }),

  // auth
  signup: (body: { email: string; password: string; displayName?: string }) =>
    req<User>(`/auth/signup`, { method: 'POST', body: JSON.stringify(body) }),
  login: (body: { email: string; password: string }) =>
    req<User>(`/auth/login`, { method: 'POST', body: JSON.stringify(body) }),
  logout: () => req<void>(`/auth/logout`, { method: 'POST' }),
  me: () => req<User>(`/auth/me`),
  updateProfile: (body: { displayName?: string; defaultBankAccountId?: string | null }) =>
    req<User>(`/auth/me`, { method: 'PUT', body: JSON.stringify(body) }),

  // orders
  order: (id: string) => req<Order>(`/orders/${encodeURIComponent(id)}`),
  timeline: (id: string) => req<TimelineEntry[]>(`/orders/${encodeURIComponent(id)}/timeline`),
  myOrders: () => req<OrderSummary[]>(`/orders`),
  retryPayment: (id: string) => req<Order>(`/orders/${encodeURIComponent(id)}/retry-payment`, { method: 'POST' }),
  cancelOrder: (id: string) => req<Order>(`/orders/${encodeURIComponent(id)}/cancel`, { method: 'POST' }),
  returnOrder: (id: string) => req<Order>(`/orders/${encodeURIComponent(id)}/return`, { method: 'POST' }),

  // systems
  recentEvents: () => req<StreamEvent[]>(`/events/recent`),

  // demo
  seed: () => req<{ products: number; categories: string[]; lowStockSkus: string[] }>(`/dev/seed`, { method: 'POST' }),
}

export const eventStreamUrl = `${BASE}/events/stream`
