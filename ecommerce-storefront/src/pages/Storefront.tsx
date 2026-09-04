import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { Category, Product } from '../lib/types'
import { rupees } from '../lib/format'
import { useCart } from '../lib/cart'
import { ExplodedView } from '../components/ExplodedViewLazy'
import { SpecPlate } from '../components/SpecPlate'
import { StockGauge } from '../components/StockGauge'

const HERO_SKU = 'ELEC-HDPH-01'

export function Storefront() {
  const { add } = useCart()
  const [hero, setHero] = useState<Product | null>(null)
  const [cats, setCats] = useState<Category[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [active, setActive] = useState<string>('')
  const [state, setState] = useState<'loading' | 'ready' | 'empty' | 'error'>('loading')
  const [seeding, setSeeding] = useState(false)

  useEffect(() => {
    let cancelled = false
    Promise.all([api.product(HERO_SKU).catch(() => null), api.categories().catch(() => [] as Category[])])
      .then(([h, c]) => {
        if (cancelled) return
        setHero(h)
        setCats(c)
      })
    return () => { cancelled = true }
  }, [])

  useEffect(() => {
    let cancelled = false
    setState('loading')
    api.products({ category: active || undefined, size: 48 })
      .then((res) => {
        if (cancelled) return
        setProducts(res.content)
        setState(res.totalElements === 0 && !active ? 'empty' : 'ready')
      })
      .catch(() => !cancelled && setState('error'))
    return () => { cancelled = true }
  }, [active])

  const heroPrice = useMemo(() => (hero ? rupees(hero.pricePaise) : ''), [hero])

  async function loadDemo() {
    setSeeding(true)
    try {
      await api.seed()
      const res = await api.products({ size: 48 })
      setProducts(res.content)
      setState('ready')
      setHero(await api.product(HERO_SKU).catch(() => null))
      setCats(await api.categories().catch(() => [] as Category[]))
    } finally {
      setSeeding(false)
    }
  }

  return (
    <>
      <section className="hero">
        <div className="page hero__inner">
          <div className="hero__copy">
            <p className="eyebrow">Nothing hidden.</p>
            <h1 className="hero__title">{hero?.name ?? 'Aurora Wireless Headphones'}</h1>
            <p className="hero__blurb">
              Precision objects for the desk and the trail — shown the way they're made,
              in exploded view. And the machine that sells them runs in the open: watch a
              real order move through inventory, payment and recovery on the{' '}
              <Link to="/systems" className="hero__link">Systems</Link> page.
            </p>
            <div className="hero__buy">
              <span className="hero__price">{heroPrice}</span>
              {hero && <StockGauge available={hero.available} />}
              <button
                className="btn"
                disabled={!hero || (hero.available ?? 0) <= 0}
                onClick={() => hero && add(hero.sku)}
              >
                Add to cart
              </button>
              {hero && <Link to={`/p/${hero.sku}`} className="btn btn--ghost">View spec</Link>}
            </div>
            <p className="hero__hint mono">drag the model to rotate</p>
          </div>
          <div className="hero__stage">
            <ExplodedView variant="headphones" className="hero__canvas" />
            <div className="hero__stage-frame" aria-hidden />
          </div>
        </div>
      </section>

      <section className="page catalog">
        <div className="catalog__head">
          <h2>Everything</h2>
          <span className="catalog__count mono">{products.length} items</span>
        </div>

        {cats.length > 0 && (
          <div className="chips" role="tablist" aria-label="Categories">
            <button className={`chip${active === '' ? ' is-active' : ''}`} onClick={() => setActive('')}>All</button>
            {cats.map((c) => (
              <button
                key={c.slug}
                className={`chip${active === c.slug ? ' is-active' : ''}`}
                onClick={() => setActive(c.slug)}
              >
                {c.name}
              </button>
            ))}
          </div>
        )}

        {state === 'empty' && (
          <div className="empty">
            <h3>The catalogue isn't loaded yet</h3>
            <p>Seed the demo catalogue — 24 products across five categories, with a couple deliberately low on stock.</p>
            <button className="btn" onClick={loadDemo} disabled={seeding}>
              {seeding ? 'Loading…' : 'Load demo catalogue'}
            </button>
          </div>
        )}
        {state === 'error' && (
          <div className="empty">
            <h3>Couldn't reach the catalogue</h3>
            <p>Is <span className="mono">ecommerce-service</span> up on :8082?</p>
          </div>
        )}
        {(state === 'ready' || state === 'loading') && (
          <div className="grid">
            {products.map((p) => <SpecPlate key={p.sku} product={p} />)}
          </div>
        )}
      </section>
    </>
  )
}
