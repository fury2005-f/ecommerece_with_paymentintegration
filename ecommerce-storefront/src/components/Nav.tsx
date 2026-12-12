import { BANK_URL } from '../lib/links'
import { useEffect, useRef } from 'react'
import { NavLink } from 'react-router-dom'
import anime from 'animejs'
import { useCart } from '../lib/cart'
import { useAuth } from '../lib/auth'
import { prefersReducedMotion } from '../lib/motion'

export function Nav() {
  const { count, bump } = useCart()
  const { user } = useAuth()
  const badgeRef = useRef<HTMLSpanElement>(null)
  const first = useRef(true)

  useEffect(() => {
    if (first.current) { first.current = false; return }
    if (!badgeRef.current || prefersReducedMotion()) return
    anime({
      targets: badgeRef.current,
      scale: [1, 1.35, 1],
      duration: 420,
      easing: 'easeOutBack',
    })
  }, [bump])

  const link = ({ isActive }: { isActive: boolean }) => `nav__link${isActive ? ' is-active' : ''}`

  return (
    <header className="nav">
      <div className="nav__inner page">
        <NavLink to="/shop" className="nav__mark" aria-label="GLASSBOX home">
          <span className="nav__mark-glyph" aria-hidden>
            <svg viewBox="0 0 32 32" width="32" height="32" fill="currentColor">
              <path d="M16 1 30 9 16 17 2 9Z M2 11.5 15 19v13L2 24.5Z M17 19l13-7.5v13L17 32Z"/>
            </svg>
          </span>
          GLASSBOX
        </NavLink>

        <nav className="nav__links" aria-label="Main">
          <NavLink to="/shop" end className={link}>Shop</NavLink>
          <NavLink to="/systems" className={link}>Systems</NavLink>
          <a className="nav__link" href={BANK_URL}>Bank</a>
          <NavLink to="/apps" className={link}>Apps</NavLink>
        </nav>
        <div className="nav__tools">
          <NavLink to="/account" className={({ isActive }) => `${link({ isActive })} nav__link--account`} title={user ? user.displayName : 'Sign in'}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"><circle cx="12" cy="7" r="4"/><path d="M4 21v-2a8 6 0 0 1 16 0v2"/></svg>
            <span>{user ? user.displayName : 'Sign in'}</span>
          </NavLink>
          <NavLink to="/cart" className={({ isActive }) => `${link({ isActive })} nav__link--cart`}>
            <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"><path d="M4 7h16l1 14H3zM8 9V6a4 4 0 1 1 8 0v3"/></svg>
            Cart
            <span ref={badgeRef} className={`nav__badge${count === 0 ? ' is-empty' : ''}`}>{count}</span>
          </NavLink>
        </div>
      </div>
    </header>
  )
}
