import { useCallback, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { useCart } from '../lib/cart'
import { useAuth } from '../lib/auth'
import { rupees } from '../lib/format'
import type { AccountPreview } from '../lib/types'

const FORCED = [
  { value: '', label: 'None — let the real balance decide' },
  { value: 'gateway_timeout', label: 'gateway_timeout — transient; paysave auto-retries' },
  { value: 'risk_block', label: 'risk_block — paysave never retries; order cancels' },
  { value: 'limit_exceeded', label: 'limit_exceeded — treated as a decline' },
]

export function Checkout() {
  const { cart, loading, refresh } = useCart()
  const { user } = useAuth()
  const navigate = useNavigate()
  const items = cart?.items ?? []

  const [account, setAccount] = useState(user?.defaultBankAccountId ?? '')
  const [preview, setPreview] = useState<AccountPreview | null>(null)
  const [checking, setChecking] = useState(false)
  const [forceFailure, setForceFailure] = useState('')
  const [customerId] = useState(() => 'shopper-' + Math.random().toString(36).slice(2, 8))
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const idemKey = useRef<string>(crypto.randomUUID())

  const runPreview = useCallback(async (id: string) => {
    const trimmed = id.trim()
    if (!trimmed) {
      setPreview(null)
      return
    }
    setChecking(true)
    try {
      setPreview(await api.accountPreview(trimmed))
    } catch {
      setPreview(null) // preview endpoint itself failed — silent, order isn't blocked
    } finally {
      setChecking(false)
    }
  }, [])

  if (loading) return <div className="page prose" aria-busy>Loading…</div>
  if (items.length === 0) {
    return (
      <div className="page empty">
        <h2>Nothing to check out</h2>
        <p>Your cart is empty. <Link to="/" className="hero__link">Back to the shop</Link>.</p>
      </div>
    )
  }

  async function placeOrder() {
    setSubmitting(true)
    setError(null)
    try {
      const res = await api.checkout(
        { customerId, bankAccountId: account.trim(), forceFailure: forceFailure || null },
        idemKey.current,
      )
      // backend cleared the Redis cart on success — pull the now-empty cart into context
      // so the nav badge and /cart reflect it without a reload
      await refresh()
      navigate(`/orders/${encodeURIComponent(res.orderId)}`)
    } catch (e) {
      setError((e as Error).message)
      // keep the same idempotency key so a retry is a true replay, not a second order
      setSubmitting(false)
    }
  }

  const hint = (() => {
    if (checking) return { cls: '', text: 'checking with the bank…' }
    if (!preview) return { cls: '', text: 'The bank looks up this real account and debits the order total from its real balance.' }
    if (preview.found) {
      return {
        cls: 'field__hint--ok',
        text: `✓ ${preview.holderName || 'account'} · balance ${rupees(preview.balancePaise ?? 0)}`,
      }
    }
    return { cls: 'field__hint--warn', text: `⚠ ${preview.note ?? 'account not confirmed'} — you can still place the order` }
  })()

  return (
    <div className="page checkout">
      <h1>Checkout</h1>
      <div className="checkout__grid">
        <section className="checkout__main">
          <div className="panel">
            <h2 className="panel__h">Order</h2>
            <ul className="checkout__lines">
              {items.map((it) => (
                <li key={it.sku}>
                  <span className="checkout__line-name">{it.name}<span className="mono checkout__line-sku"> · {it.sku} × {it.qty}</span></span>
                  <span className="mono">{rupees(it.lineTotalPaise)}</span>
                </li>
              ))}
            </ul>
            <div className="checkout__total"><span>Total</span><span className="mono">{rupees(cart?.totalPaise ?? 0)}</span></div>
          </div>

          <div className="panel panel--demo">
            <div className="panel__h-row">
              <h2 className="panel__h">Payment</h2>
              <span className="tagline mono">real account · real balance</span>
            </div>

            <label className="field">
              <span className="field__label">Bank account number</span>
              <input
                value={account}
                onChange={(e) => { setAccount(e.target.value); setPreview(null) }}
                onBlur={(e) => runPreview(e.target.value)}
                placeholder="e.g. A0006"
                autoComplete="off"
                spellCheck={false}
                inputMode="text"
              />
              <span className={`field__hint ${hint.cls}`}>{hint.text}</span>
            </label>

            <label className="field">
              <span className="field__label">Force a failure <span className="mono">(optional override)</span></span>
              <select value={forceFailure} onChange={(e) => setForceFailure(e.target.value)}>
                {FORCED.map((f) => <option key={f.value} value={f.value}>{f.label}</option>)}
              </select>
              <span className="field__hint">Injected into the <span className="mono">PaymentRequested</span> event; the bank honours it without touching a balance. Leave as “None” for the real-balance path.</span>
            </label>

            <div className="field field--static">
              <span className="field__label">{user ? 'Ordering as' : 'Customer'}</span>
              <span className="mono">{user ? user.email : customerId}</span>
            </div>
            <div className="field field--static">
              <span className="field__label">Idempotency-Key</span>
              <span className="mono">{idemKey.current.slice(0, 18)}…</span>
            </div>
            <p className="field__hint">
              No account yet? Create one in the <a href="http://localhost:8083/console" target="_blank" rel="noreferrer">Bank Console</a> and deposit some funds first.
              {!user && <> To keep a history and be able to cancel/return, <Link to="/account" className="hero__link">sign in</Link> first.</>}
            </p>
          </div>

          {error && <p className="checkout__error">Couldn't place the order: {error}</p>}

          <button className="btn checkout__place" onClick={placeOrder} disabled={submitting || !account.trim()}>
            {submitting ? 'Placing…' : `Place order · ${rupees(cart?.totalPaise ?? 0)}`}
          </button>
        </section>

        <aside className="checkout__aside">
          <h2 className="checkout__aside-h">What happens next</h2>
          <ol className="flow">
            <li><span className="mono">OrderCreated</span> — order written with the cart snapshot, in one transaction with an outbox row.</li>
            <li><span className="mono">InventoryReserved</span> — stock held under a row lock.</li>
            <li><span className="mono">PaymentRequested</span> → the bank looks up <span className="mono">{account.trim() || 'your account'}</span> and debits its real balance.</li>
            <li>Clears → <span className="mono">OrderConfirmed</span> → <span className="mono">OrderFulfilled</span>.</li>
            <li>No such account / not enough funds → order holds in <span className="mono">RECOVERING</span>; paysave works it and reports back.</li>
          </ol>
          <p className="checkout__aside-note">You'll land on the order page and can watch every step arrive live.</p>
        </aside>
      </div>
    </div>
  )
}
