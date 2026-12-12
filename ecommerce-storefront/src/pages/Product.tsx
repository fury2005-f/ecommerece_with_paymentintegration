import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api } from '../lib/api'
import type { Product as ProductT } from '../lib/types'
import { rupees } from '../lib/format'
import { useCart } from '../lib/cart'
import { ExplodedView } from '../components/ExplodedViewLazy'
import { Photo } from '../components/Photo'
import { preview } from '../lib/preview'
import { StockGauge } from '../components/StockGauge'


const THREE_D: Record<string, 'headphones' | 'lantern'> = {
  'ELEC-HDPH-01': 'headphones',
  'OUTD-LNTN-04': 'lantern',
}

function variantFor(p: ProductT): 'headphones' | 'lantern' | null {
  return THREE_D[p.sku] ?? null
}

export function Product() {
  const { sku = '' } = useParams()
  const navigate = useNavigate()
  const { add } = useCart()
  const [p, setP] = useState<ProductT | null>(null)
  const [qty, setQty] = useState(1)
  const [state, setState] = useState<'loading' | 'ready' | 'missing'>('loading')
  const [added, setAdded] = useState(false)

  useEffect(() => {
    let cancelled = false
    setState('loading')
    api.product(sku)
      .then((prod) => { if (!cancelled) { setP(prod); setState('ready') } })
      .catch(error => {
        if (cancelled) return
        const sample = !error.status || error.status >= 500 ? preview.find(row => row.sku === sku) : null
        if (sample) { setP(sample); setState('ready') }
        else setState('missing')
      })
    return () => { cancelled = true }
  }, [sku])

  if (state === 'missing') {
    return (
      <div className="page prose">
        <h2>Product not found</h2>
        <p><span className="mono">{sku}</span> isn't in the shop. <Link to="/shop" className="hero__link">Back to the shop</Link>.</p>
      </div>
    )
  }
  if (!p || state === "loading") return <div className="page pdp pdp--skeleton" aria-busy />

  const variant = variantFor(p)
  const out = (p.available ?? 0) <= 0
  const maxQty = Math.max(1, p.available ?? 1)

  return (
    <article className="page pdp">
      <div className="pdp__stage">
        {variant
          ? <ExplodedView variant={variant} className="pdp__canvas" fallback={<Photo sku={p.sku} />} />
          : <Photo sku={p.sku} />}
        {variant && <p className="pdp__hint">Drag to rotate the exploded view</p>}
      </div>

      <div className="pdp__panel">
        <nav className="crumb" aria-label="Breadcrumb"><Link to="/shop">Shop</Link><span aria-hidden> / </span><span className="mono">{p.sku}</span></nav>
        <h1 className="pdp__title">{p.name}</h1>
        <p className="pdp__desc">{p.description}</p>

        <dl className="spec">
          <div><dt>Price</dt><dd className="spec__price">{rupees(p.pricePaise)}</dd></div>
          <div><dt>Availability</dt><dd>{p.available == null ? "Offline preview" : <StockGauge available={p.available} />}</dd></div>
          <div><dt>Product code</dt><dd className="mono">{p.sku}</dd></div>
        </dl>

        <div className="pdp__buy">
          <div className="qty" role="group" aria-label="Quantity">
            <span className="qty__label">Qty</span>
            <button className="qty__step" onClick={() => setQty((q) => Math.max(1, q - 1))} aria-label="Decrease quantity">–</button>
            <input
              className="qty__input mono"
              aria-label="Quantity"
              type="number"
              min={1}
              max={maxQty}
              value={qty}
              onChange={(e) => setQty(Math.min(maxQty, Math.max(1, Number(e.target.value) || 1)))}
            />
            <button
              className="qty__step"
              onClick={() => setQty((q) => Math.min(maxQty, q + 1))}
              disabled={qty >= maxQty}
              title={qty >= maxQty ? `Only ${maxQty} in stock` : undefined}
              aria-label="Increase quantity"
            >+</button>
          </div>
          <button
            className="btn"
            disabled={out}
            onClick={async () => { await add(p.sku, qty); setAdded(true); setTimeout(() => setAdded(false), 1600) }}
          >
            {p.available == null ? 'Offline' : out ? 'Out of stock' : added ? 'Added to cart' : 'Add to cart'}
          </button>
          <button
            className="btn btn--ghost"
            disabled={out}
            onClick={async () => { await add(p.sku, qty); navigate('/checkout') }}
          >
            Buy now
          </button>
        </div>
      </div>
    </article>
  )
}
