import { useEffect, useCallback, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { useCart } from '../lib/cart'
import { useAuth } from '../lib/auth'
import { rupees } from '../lib/format'
import { hosted, BANK_URL } from '../lib/links'
import type { AccountPreview } from '../lib/types'

const FORCED = [
  { value: '', label: 'None: use the real balance' },
  { value: 'gateway_timeout', label: 'Temporary bank error: retried automatically' },
  { value: 'risk_block', label: 'Payment blocked: the order is cancelled' },
  { value: 'limit_exceeded', label: 'Over the limit: treated as declined' },
]

export function Checkout() {
  const { cart, loading, refresh } = useCart()
  const { user } = useAuth()
  const navigate = useNavigate()
  const items = cart?.items ?? []

  const [account, setAccount] = useState((hosted ? null : sessionStorage.getItem('bankId')) || user?.defaultBankAccountId || '')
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
      setPreview(null) // preview endpoint itself failed: silent, the order isn't blocked
    } finally {
      setChecking(false)
    }
  }, [])

  useEffect(() => {
    if (hosted && account) void runPreview(account)
  }, [account, runPreview])

  if (loading) return <div className="page prose" aria-busy>Loading checkout…</div>
  if (items.length === 0) {
    return (
      <div className="page empty">
        <h2>Nothing to check out</h2>
        <p>Your cart is empty. <Link to="/shop" className="hero__link">Back to the shop</Link>.</p>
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
      // backend cleared the cart on success: pull the empty cart into context so the badge updates
      await refresh()
      navigate(`/orders/${encodeURIComponent(res.orderId)}`)
    } catch (e) {
      setError((e as Error).message)
      // same idempotency key, so a retry is a replay of this order, not a second one
      setSubmitting(false)
    }
  }

  const hint = (() => {
    if (checking) return { cls: '', text: 'Checking the account with the bank…' }
    if (!preview) return { cls: '', text: 'We take the order total from this account’s balance.' }
    if (preview.found) {
      return {
        cls: 'field__hint--ok',
        text: `Account found: ${preview.holderName || 'account holder'}, balance ${rupees(preview.balancePaise ?? 0)}.`,
      }
    }
    return { cls: 'field__hint--warn', text: `We couldn't confirm this account${preview.note ? ` (${preview.note})` : ''}. Check your account before placing the order.` }
  })()

  return (
    <div className="page checkout">
      <h1>Checkout</h1>
      <div className="checkout__grid">
        <section className="checkout__main">
          <div className="panel">
            <h2 className="panel__h">Your order</h2>
            <ul className="checkout__lines">
              {items.map((it) => (
                <li key={it.sku}>
                  <span className="checkout__line-name">{it.name}<span className="mono checkout__line-sku"> · {it.qty} × {rupees(it.unitPaise)}</span></span>
                  <span className="mono">{rupees(it.lineTotalPaise)}</span>
                </li>
              ))}
            </ul>
            <div className="checkout__total"><span>Total</span><span className="mono">{rupees(cart?.totalPaise ?? 0)}</span></div>
          </div>

          <div className="panel">
            <h2 className="panel__h">Payment</h2>
            <label className="field">
              <span className="field__label">Pay from</span>
              <input
                value={account} readOnly={hosted}
                onChange={(e) => { setAccount(e.target.value); setPreview(null) }}
                onBlur={(e) => runPreview(e.target.value)}
                placeholder="Bank account number, e.g. A0006"
                autoComplete="off"
                spellCheck={false}
                inputMode="text"
                aria-describedby="pay-from-hint"
              />
              <span id="pay-from-hint" className={`field__hint ${hint.cls}`} aria-live="polite">{hint.text}</span>
            </label>

            <div className="field field--static">
              <span className="field__label">{user ? 'Ordering as' : 'Ordering as guest'}</span>
              <span className="mono">{user ? user.email : customerId}</span>
            </div>
            <p className="field__hint">
              Need more demo money? <a href={BANK_URL} target="_blank" rel="noreferrer">Open the bank</a> and add funds first.
              {!user && <> To keep a history and cancel or return orders, <Link to="/account" className="hero__link">sign in</Link> first.</>}
            </p>
          </div>

          {!hosted && <section className="demo" aria-labelledby="demo-h">
            <h2 className="demo__h" id="demo-h">Demo controls</h2>
            <p className="demo__lede">For trying out failures. Leave these alone to pay with the real balance.</p>
            <label className="field">
              <span className="field__label">Force a failure</span>
              <select value={forceFailure} onChange={(e) => setForceFailure(e.target.value)}>
                {FORCED.map((f) => <option key={f.value} value={f.value}>{f.label}</option>)}
              </select>
            </label>
            <div className="field field--static">
              <span className="field__label">Idempotency key</span>
              <span className="mono">{idemKey.current.slice(0, 18)}…</span>
            </div>
          </section>}

          {error && <p className="checkout__error" role="alert">We couldn't place your order. {error}</p>}

          <button className="btn checkout__place" onClick={placeOrder} disabled={submitting || !account.trim()}>
            {submitting ? 'Placing your order…' : `Place order for ${rupees(cart?.totalPaise ?? 0)}`}
          </button>
        </section>

        <aside className="checkout__aside">
          <h2 className="checkout__aside-h">What happens next</h2>
          {hosted ? <p>Your demo balance is charged when you place the order. Return it from your order page to receive a refund.</p> : <ol className="flow">
            <li>We reserve the items for your order.</li>
            <li>We take the total from the bank account you entered.</li>
            <li>When the payment clears, the order is confirmed and fulfilled.</li>
            <li>If the payment doesn't go through, we retry it automatically and keep your items reserved.</li>
          </ol>}
          <p className="checkout__aside-note">
            You'll land on the order page, where each step shows up as it happens.
            The full technical view is on the <Link to="/systems">Systems</Link> page.
          </p>
        </aside>
      </div>
    </div>
  )
}
