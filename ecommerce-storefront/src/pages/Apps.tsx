import { Link } from 'react-router-dom'
import { BANK_URL } from '../lib/links'

/** Drawn in the same 1.6 stroke as the GLASSBOX mark. */
function BankIcon() {
  return (
    <svg className="apps__icon" viewBox="0 0 40 40" width="40" height="40" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden>
      <path d="M5 15 20 6l15 9" />
      <path d="M5 15h30" />
      <path d="M9 18v13M16 18v13M24 18v13M31 18v13" />
      <path d="M5 34h30" />
    </svg>
  )
}

function ShopIcon() {
  return (
    <svg className="apps__icon" viewBox="0 0 40 40" width="40" height="40" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden>
      <path d="M7 14h26l-2 20H9L7 14Z" />
      <path d="M14 14v-3a6 6 0 0 1 12 0v3" />
      <path d="M15 22h10" />
    </svg>
  )
}

function Arrow() {
  return (
    <svg viewBox="0 0 16 16" width="14" height="14" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden>
      <path d="M3 8h10M9 4l4 4-4 4" />
    </svg>
  )
}

export function Apps() {
  return (
    <div className="apps-page">
      <header className="apps-page__top">
        <div className="page apps-page__top-inner">
          <span className="nav__mark">
            <span className="nav__mark-glyph" aria-hidden>
              <svg viewBox="0 0 28 28" width="22" height="22">
                <rect x="4" y="4" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.6" />
                <path d="M4 4l20 20M24 4L4 24" stroke="var(--signal)" strokeWidth="1.2" />
              </svg>
            </span>
            GLASSBOX
          </span>
        </div>
      </header>

      <main className="apps-page__main">
        <div className="page apps-page__inner">
          <h1 className="apps-page__title">Choose an app</h1>
          <p className="apps-page__lede">
            Both apps use the same bank account. Use the bank to add or take out money,
            and the shop to spend it.
          </p>

          <div className="apps">
            <a className="apps__tile" href={BANK_URL}>
              <BankIcon />
              <h2 className="apps__name">Ultimate Bank</h2>
              <p className="apps__desc">See your account, add money or take it out.</p>
              <span className="apps__open">Open the bank <Arrow /></span>
            </a>
            <Link className="apps__tile" to="/">
              <ShopIcon />
              <h2 className="apps__name">GLASSBOX Shop</h2>
              <p className="apps__desc">Buy with the money in your bank account.</p>
              <span className="apps__open">Open the shop <Arrow /></span>
            </Link>
          </div>
        </div>
      </main>
    </div>
  )
}
