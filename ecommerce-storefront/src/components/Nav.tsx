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

  return (
    <header className="nav">
      <div className="nav__inner page">
        <NavLink to="/" className="nav__mark" aria-label="GLASSBOX home">
          <span className="nav__mark-glyph" aria-hidden>
            <svg viewBox="0 0 28 28" width="22" height="22">
              <rect x="4" y="4" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.6" />
              <path d="M4 4l20 20M24 4L4 24" stroke="var(--signal)" strokeWidth="1.2" />
            </svg>
          </span>
          GLASSBOX
        </NavLink>

        <nav className="nav__links">
          <NavLink to="/" end className={({ isActive }) => `nav__link${isActive ? ' is-active' : ''}`}>Shop</NavLink>
          <NavLink to="/systems" className={({ isActive }) => `nav__link${isActive ? ' is-active' : ''}`}>Systems</NavLink>
          <NavLink to="/account" className={({ isActive }) => `nav__link${isActive ? ' is-active' : ''}`}>
            {user ? user.displayName : 'Sign in'}
          </NavLink>
          <NavLink to="/cart" className={({ isActive }) => `nav__link nav__link--cart${isActive ? ' is-active' : ''}`}>
            Cart
            <span ref={badgeRef} className={`nav__badge${count === 0 ? ' is-empty' : ''}`}>{count}</span>
          </NavLink>
        </nav>
      </div>
    </header>
  )
}
