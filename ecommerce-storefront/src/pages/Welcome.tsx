import { useState, type FormEvent } from 'react'
import { rupeesExact } from '../lib/format'
import { hosted } from '../lib/links'
import { useAuth } from '../lib/auth'
import '../styles/welcome.css'

type Screen = 'start' | 'connect' | 'open' | 'ready'
interface Bank {
  accountId: string
  balancePaise: number
  accessCode?: string
}

export function Welcome() {
  const { user } = useAuth()
  const [screen, setScreen] = useState<Screen>(() => (location.search === '?open' ? 'open' : 'start'))
  const [account, setAccount] = useState<Bank>()
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [copied, setCopied] = useState(false)
  const saved = hosted ? user?.defaultBankAccountId : sessionStorage.getItem('bankId')
  function show(step: Screen) {
    setError('')
    setScreen(step)
  }
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (busy) return
    const data = new FormData(e.currentTarget)
    const opening = screen === 'open'
    const id = code.trim().toUpperCase()
    const path = opening ? '/accounts' : hosted ? '/accounts/connect' : '/accounts/' + encodeURIComponent(id)
    setBusy(true)
    setError('')
    try {
      const response = await fetch(
        path,
        opening || hosted
          ? {
              method: 'POST',
              headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
              body: JSON.stringify(
                opening
                  ? {
                      customerName: String(data.get('name')).trim(),
                      openingBalancePaise: Math.round(Number(data.get('amount')) * 100),
                      accountType: 'Saving',
                    }
                  : { code: id },
              ),
            }
          : {},
      )
      const result = await response.json().catch(() => null)
      if (!response.ok || !result?.accountId) {
        throw new Error(
          result?.message ||
            (response.status === 404
              ? 'Account not found. Check your number.'
              : 'Could not connect to the bank. Please retry.'),
        )
      }
      if (!hosted) {
        sessionStorage.setItem('bankId', result.accountId)
        localStorage.setItem('ultimateBank.accountId', result.accountId)
      }
      if (!opening) {
        location.assign('/shop')
        return
      }
      setAccount(result)
      show('ready')
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }
  return (
    <main className="welcome">
      <header>
        <a href="/" className="nav__mark">
          <svg width="31" height="31" viewBox="0 0 32 32" fill="var(--signal)" aria-hidden>
            <path d="M16 1 30 9 16 17 2 9Z M2 11.5 15 19v13L2 24.5Z M17 19l13-7.5v13L17 32Z" />
          </svg>
          GLASSBOX
        </a>
        <span>Student demo &middot; Simulated money</span>
      </header>
      <div className="welcome-body">
        <section key={screen} className="welcome-copy">
          {screen === 'start' ? (
            <>
              <h1>
                Do you have an <em>Ultimate Bank</em> account?
              </h1>
              <p>Connect your demo account to shop at Glassbox, pay for orders and track refunds.</p>
              <div className="welcome-actions">
                <button className="btn" onClick={() => (saved ? location.assign('/shop') : show('connect'))}>
                  {saved ? 'Yes, continue with ' + saved : 'Yes, I have an account'}{' '}
                  <span aria-hidden>&rarr;</span>
                </button>
                <button className="btn btn--ghost" onClick={() => show('open')}>
                  No, create an account
                </button>
                {saved && (
                  <button className="alternate" onClick={() => show('connect')}>
                    Use a different account
                  </button>
                )}
              </div>
            </>
          ) : screen === 'ready' && account ? (
            <>
              <h1>
                Your account <em>is ready.</em>
              </h1>
              <p>
                {account.accountId} &middot; {rupeesExact(account.balancePaise)} in demo funds
              </p>
              {account.accessCode && (
                <div className="access-code">
                  Save this private code to reconnect on another device. Anyone with it can access this demo
                  account.
                  <code>{account.accessCode}</code>
                  <button
                    className="alternate"
                    onClick={async () => {
                      try {
                        await navigator.clipboard.writeText(account.accessCode!)
                        setCopied(true)
                      } catch {
                        setError('Select the code above and copy it manually.')
                      }
                    }}
                  >
                    {copied ? 'Copied' : 'Copy code'}
                  </button>
                </div>
              )}
              <a className="btn" href="/shop">
                Continue to the shop &rarr;
              </a>
            </>
          ) : (
            <>
              <button className="alternate" onClick={() => show('start')} disabled={busy}>
                &larr; Back
              </button>
              <h1>{screen === 'connect' ? 'Connect your account' : 'Create a demo account'}</h1>
              <form onSubmit={submit}>
                {screen === 'connect' ? (
                  <>
                    <label>
                      {hosted ? 'Private access code or sample account' : 'Account number'}
                      <input
                        required
                        autoComplete="off"
                        maxLength={48}
                        value={code}
                        onChange={(e) => setCode(e.target.value)}
                        placeholder="e.g. A0001"
                      />
                    </label>
                    <button className="alternate" type="button" onClick={() => setCode('A0001')}>
                      Try sample account A0001
                    </button>
                  </>
                ) : (
                  <>
                    <label>
                      Nickname
                      <input
                        name="name"
                        required
                        maxLength={50}
                        placeholder="Use a fictional name"
                        autoComplete="off"
                      />
                    </label>
                    <label>
                      Opening balance in demo rupees
                      <input
                        name="amount"
                        type="number"
                        inputMode="decimal"
                        min="0"
                        step="0.01"
                        max="500000"
                        defaultValue="25000"
                        required
                      />
                    </label>
                  </>
                )}
                <button className="btn" disabled={busy}>
                  {busy ? 'Connecting...' : screen === 'connect' ? 'Verify and shop' : 'Create account'}{' '}
                  &rarr;
                </button>
                {screen === 'connect' && (
                  <button type="button" className="alternate" disabled={busy} onClick={() => show('open')}>
                    Create a new account
                  </button>
                )}
              </form>
            </>
          )}
          {error && <p role="alert">{error}</p>}
        </section>
        <div className="card-stage" aria-hidden>
          <div className="bank-card">
            <svg className="engraving" viewBox="0 0 460 290" preserveAspectRatio="none">
              {Array.from({ length: 52 }, (_, i) => (
                <path
                  key={i}
                  d={`M-20 ${235 + i * 3} C190 ${20 - i * 3},270 ${390 - i * 7},480 ${80 + i * 4}`}
                />
              ))}
            </svg>
            <b>Ultimate Bank</b>
            <svg className="chip-metal" viewBox="0 0 60 46" fill="none" stroke="#795d30" strokeWidth=".9">
              <rect x="19" y="10" width="22" height="26" rx="6" />
              <path d="M0 11h14l6 6M0 23h19M0 35h14l6-6M60 11H46l-6 6M60 23H41M60 35H46l-6-6M30 10V0m0 36v10" />
            </svg>
            <span>GLASSBOX</span>
            <small>DEMO</small>
          </div>
        </div>
      </div>
    </main>
  )
}
