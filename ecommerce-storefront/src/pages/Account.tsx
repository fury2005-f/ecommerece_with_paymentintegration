import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { rupees } from '../lib/format'
import { hosted, BANK_URL } from '../lib/links'
import type { OrderSummary } from '../lib/types'
import { OrderStatusTag } from '../components/state'

export function Account() {
  const { user, loading } = useAuth()
  if (loading) return <div className="page prose" aria-busy>Loading…</div>
  return (
    <div className="page account">
      <h1>Account</h1>
      {user ? <SignedIn /> : <SignedOut />}
    </div>
  )
}

/* ------------------------------------------------------------------ signed out */

function SignedOut() {
  const { login, signup } = useAuth()
  const [mode, setMode] = useState<'login' | 'signup'>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      if (mode === 'login') await login(email.trim(), password)
      else await signup(email.trim(), password, displayName.trim() || undefined)
    } catch (err) {
      setError((err as Error).message)
      setBusy(false)
    }
  }

  return (
    <div className="account__grid">
      <section className="panel account__auth">
        <div className="account__tabs" role="tablist">
          <button role="tab" aria-selected={mode === 'login'} className={mode === 'login' ? 'is-active' : ''}
            onClick={() => { setMode('login'); setError(null) }}>Sign in</button>
          <button role="tab" aria-selected={mode === 'signup'} className={mode === 'signup' ? 'is-active' : ''}
            onClick={() => { setMode('signup'); setError(null) }}>Create account</button>
        </div>

        <form onSubmit={submit}>
          <label className="field">
            <span className="field__label">Email</span>
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required
              autoComplete="email" placeholder="you@example.com" />
          </label>
          <label className="field">
            <span className="field__label">Password</span>
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              minLength={8} placeholder={mode === 'signup' ? 'at least 8 characters' : ''} />
          </label>
          {mode === 'signup' && (
            <label className="field">
              <span className="field__label">Name <span className="field__hint">optional</span></span>
              <input value={displayName} onChange={(e) => setDisplayName(e.target.value)}
                autoComplete="name" placeholder="how we address you" />
            </label>
          )}
          {error && <p className="checkout__error">{error}</p>}
          <button className="btn account__submit" disabled={busy}>
            {busy ? '…' : mode === 'login' ? 'Sign in' : 'Create account'}
          </button>
        </form>
      </section>

      <aside className="account__aside">
        <h2 className="checkout__aside-h">Why sign in</h2>
        <ul className="flow">
          <li>Your orders are kept against this account — see the full history any time.</li>
          <li>Cancel an order before it ships, or return it after — the charge is credited back to your bank account.</li>
          <li>Save a default bank account so checkout is one field shorter.</li>
        </ul>
        <p className="checkout__aside-note">Checking out as a guest still works — you just won't have a history or be able to cancel/return.</p>
      </aside>
    </div>
  )
}

/* ------------------------------------------------------------------- signed in */

function SignedIn() {
  const { user, logout, updateProfile } = useAuth()
  const [orders, setOrders] = useState<OrderSummary[] | null>(null)
  const [name, setName] = useState(user!.displayName)
  const [acct, setAcct] = useState(user!.defaultBankAccountId ?? '')
  const [savedMsg, setSavedMsg] = useState<string | null>(null)
  const [profileErr, setProfileErr] = useState<string | null>(null)

  useEffect(() => {
    api.myOrders().then(setOrders).catch(() => setOrders([]))
  }, [])

  async function saveProfile(e: React.FormEvent) {
    e.preventDefault()
    setSavedMsg(null)
    setProfileErr(null)
    try {
      await updateProfile({ displayName: name.trim(), defaultBankAccountId: acct.trim() || null })
      setSavedMsg('Saved.')
    } catch (err) {
      setProfileErr((err as Error).message)
    }
  }

  return (
    <div className="account__grid">
      <section className="account__main">
        <div className="panel">
          <div className="panel__h-row">
            <h2 className="panel__h">Profile</h2>
            <button className="btn btn--ghost account__logout" onClick={() => void logout()}>Sign out</button>
          </div>
          <form onSubmit={saveProfile}>
            <div className="field field--static">
              <span className="field__label">{hosted ? 'Account number' : 'Email'}</span>
              <span className="mono">{user!.email}</span>
            </div>
            <label className="field">
              <span className="field__label">Name</span>
              <input value={name} onChange={(e) => setName(e.target.value)} />
            </label>
            <label className="field">
              <span className="field__label">Default bank account</span>
              <input readOnly={hosted} value={acct} onChange={(e) => setAcct(e.target.value)} placeholder="e.g. A0006" autoComplete="off" />
              <span className="field__hint">
                Used at checkout. Manage funds in the{' '}
                <a href={BANK_URL} target="_blank" rel="noreferrer">bank</a>.
              </span>
            </label>
            {profileErr && <p className="checkout__error">{profileErr}</p>}
            <button className="btn account__submit">Save</button>
            {savedMsg && <span className="account__saved">{savedMsg}</span>}
          </form>
        </div>

        <div className="panel">
          <h2 className="panel__h">Your orders</h2>
          {orders === null && <p className="tl__empty">Loading…</p>}
          {orders?.length === 0 && <p className="tl__empty">You haven’t placed an order yet. <Link to="/shop" className="hero__link">Browse the shop</Link>.</p>}
          <ul className="account__orders">
            {(orders ?? []).map((o) => (
              <li key={o.id}>
                <Link to={`/orders/${encodeURIComponent(o.id)}`} className="account__order">
                  <span className="mono account__order-id">{o.id.replace('ord_', '')}</span>
                  <span className="account__order-meta">
                    {new Date(o.createdAt).toLocaleDateString()} · {o.itemCount} item{o.itemCount === 1 ? '' : 's'}
                  </span>
                  <OrderStatusTag status={o.status} />
                  <span className="mono account__order-total">
                    {rupees(o.totalPaise)}
                    {o.refundedPaise > 0 && <span className="account__refunded"> · {rupees(o.refundedPaise)} refunded</span>}
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </div>
      </section>
    </div>
  )
}
