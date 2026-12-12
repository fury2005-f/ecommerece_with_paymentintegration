import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import anime from 'animejs'
import { useCart } from '../lib/cart'
import { rupees } from '../lib/format'
import { prefersReducedMotion } from '../lib/motion'
import { ProductGlyph } from '../components/ProductGlyph'
import { Ticker } from '../components/Ticker'

export function CartPage() {
  const { cart, loading, setQty, remove } = useCart()
  const navigate = useNavigate()
  const items = cart?.items ?? []

  // lines present on first render are "seen" and don't animate in; ones added later do
  const seenRef = useRef<Set<string> | null>(null)
  if (seenRef.current === null) seenRef.current = new Set(items.map((i) => i.sku))
  const seen = seenRef.current
  useEffect(() => { items.forEach((i) => seen.add(i.sku)) })

  const liRefs = useRef<Map<string, HTMLLIElement>>(new Map())
  const [removing, setRemoving] = useState<Set<string>>(new Set())

  function handleRemove(sku: string) {
    if (removing.has(sku)) return
    setRemoving((s) => new Set(s).add(sku))
    const el = liRefs.current.get(sku)
    if (el && !prefersReducedMotion()) {
      anime({
        targets: el,
        opacity: [1, 0],
        height: [el.offsetHeight, 0],
        paddingTop: 0,
        paddingBottom: 0,
        duration: 200,
        easing: 'easeInQuad',
        complete: () => remove(sku),
      })
    } else {
      remove(sku)
    }
  }

  if (loading) return <div className="page prose" aria-busy>Loading cart…</div>

  if (items.length === 0) {
    return (
      <div className="page empty empty--cart">
        <h2>Your cart is empty</h2>
        <p>Add something from the shop and it will appear here. Items stay in your cart for seven days.</p>
        <Link to="/" className="btn">Browse the shop</Link>
      </div>
    )
  }

  return (
    <div className="page cart">
      <h1>Your cart</h1>
      <div className="cart__grid">
        <ul className="cart__lines">
          {items.map((it) => (
            <li
              key={it.sku}
              ref={(el) => { if (el) liRefs.current.set(it.sku, el); else liRefs.current.delete(it.sku) }}
              className={`cart-line${seen.has(it.sku) ? '' : ' is-fresh'}${removing.has(it.sku) ? ' is-removing' : ''}`}
            >
              <div className="cart-line__fig"><ProductGlyph sku={it.sku} className="cart-line__glyph" /></div>
              <div className="cart-line__id">
                <Link to={`/p/${it.sku}`} className="cart-line__name">{it.name}</Link>
                <span className="mono cart-line__sku">{it.sku}</span>
                {it.qty >= it.available && (
                  <span className="cart-line__cap">only {it.available} in stock</span>
                )}
              </div>
              <div className="cart-line__qty">
                <button className="qty__step" onClick={() => setQty(it.sku, it.qty - 1)} aria-label="Decrease">–</button>
                <Ticker value={it.qty} className="mono" />
                <button
                  className="qty__step"
                  onClick={() => setQty(it.sku, it.qty + 1)}
                  disabled={it.qty >= it.available}
                  title={it.qty >= it.available ? `only ${it.available} in stock` : undefined}
                  aria-label="Increase"
                >+</button>
              </div>
              <div className="cart-line__price mono">{rupees(it.lineTotalPaise)}</div>
              <button className="cart-line__rm" onClick={() => handleRemove(it.sku)} aria-label={`Remove ${it.name}`}>Remove</button>
            </li>
          ))}
        </ul>

        <aside className="cart__summary">
          <h2 className="cart__summary-h">Order summary</h2>
          <div className="cart__row">
            <span>Items</span>
            <Ticker value={items.reduce((n, i) => n + i.qty, 0)} className="mono" />
          </div>
          <div className="cart__row cart__row--total"><span>Total</span><span className="mono">{rupees(cart?.totalPaise ?? 0)}</span></div>
          <button className="btn cart__checkout" onClick={() => navigate('/checkout')}>Checkout</button>
          <p className="cart__note">The total is paid from your bank account when you place the order. If the payment doesn't go through, we retry it and tell you on the order page.</p>
        </aside>
      </div>
    </div>
  )
}
