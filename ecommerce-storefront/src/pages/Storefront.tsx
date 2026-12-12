import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { Category, Product } from '../lib/types'
import { rupees } from '../lib/format'
import { useCart } from '../lib/cart'
import { ExplodedView } from '../components/ExplodedViewLazy'
import { SpecPlate } from '../components/SpecPlate'
import { preview, previewCategories } from '../lib/preview'

const HERO_SKU = 'ELEC-HDPH-01'

export function Storefront() {
  const { add } = useCart()
  const [hero, setHero] = useState<Product | null>(null)
  const [cats, setCats] = useState<Category[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [active, setActive] = useState<string>('')
  const [state, setState] = useState<'loading' | 'ready' | 'empty' | 'error'>('loading')
  const [model, setModel] = useState(false)
  const [query, setQuery] = useState('')
  const [sort, setSort] = useState('')
  const [feedback, setFeedback] = useState('')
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
    setState(previous => previous === 'error' ? previous : 'loading')
    api.products({ category: active || undefined, size: 48 })
      .then((res) => {
        if (cancelled) return
        setProducts(res.content)
        setState(res.totalElements === 0 && !active ? 'empty' : 'ready')
      })
      .catch(() => !cancelled && setState('error'))
    return () => { cancelled = true }
  }, [active])

  const offline = state === 'error'
  const featured = hero ?? preview[0]
  const categories = offline ? previewCategories : cats
  const results = useMemo(() => {
    const source = offline ? preview.filter(p => !active || p.slug === active) : products
    const filtered = source.filter(p => p.name.toLowerCase().includes(query.trim().toLowerCase()))
    if (sort) filtered.sort((a,b) => (sort === 'low' ? 1 : -1) * (a.pricePaise-b.pricePaise))
    return filtered
  }, [products, offline, active, query, sort])

  async function buy() {
    setFeedback('Adding...')
    try { await add(featured.sku); setFeedback('Added to cart') }
    catch { setFeedback('Try again') }
    setTimeout(() => setFeedback(''), 2000)
  }

  async function loadDemo() {
    setSeeding(true)
    try {
      await api.seed()
      const res = await api.products({ size: 48 })
      setProducts(res.content)
      setState('ready')
      setHero(await api.product(HERO_SKU).catch(() => null))
      setCats(await api.categories().catch(() => [] as Category[]))
    } catch {
      setState('error')
    } finally {
      setSeeding(false)
    }
  }

  return (
    <>
      <section className="showcase">
        <svg className="waves" viewBox="0 0 900 500" preserveAspectRatio="none" aria-hidden>
          {Array.from({length: 36}, (_, i) =>
            <path key={i} d={`M0 ${315+i*3} C230 ${300-i*9}, 310 ${600-i*6}, 540 ${250+i*4} S780 ${40+i*10}, 955 ${120+i*6}`} />
          )}
        </svg>
        <div className="page showcase-inner">
          <div className="pitch">
            <div className="eyebrow">
              <svg width="25" height="21" viewBox="0 0 25 21" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" aria-hidden>
                <path d="M2 9v3m5-7v11m5-14v17m5-13v9m5-6v3"/>
              </svg>
              Featured product
            </div>
            <h1>{featured.name}</h1>
            <p>40 mm drivers, memory foam ear pads and up to 30 hours of wireless listening.</p>
            <strong>{rupees(featured.pricePaise)}</strong>
            <div className="actions">
              {hero && !offline && <button className="btn" onClick={buy} disabled={!hero.available || feedback === 'Adding...'}>{!hero.available ? 'Out of stock' : feedback || 'Add to cart'}</button>}
              <Link className={hero && !offline ? 'btn btn--ghost' : 'btn'} to={'/p/'+featured.sku}>View details <span aria-hidden>&rarr;</span></Link>
              {(!hero || offline) && <a className="btn btn--ghost" href="#catalog">Shop all</a>}
            </div>
          </div>
          <div className="stage">
            {model ? <ExplodedView className="model" fallback={<img src="/aurora.png" alt="Aurora headphones" />} />
              : <img src="/aurora.png" alt="Graphite Aurora wireless headphones" />}
            <button className="spin" aria-pressed={model} onClick={() => setModel(!model)}>
              <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1.65" aria-hidden>
                <path d="M12 1 22 6.5v11L12 23 2 17.5v-11zM2 6.5 12 12l10-5.5M12 12v11"/>
              </svg>
              {model ? 'View photo' : 'View in 3D'}
            </button>
          </div>
        </div>
      </section>
      <section className="page catalog" id="catalog">
        <div className="catalog__head">
          <h2>All products <sup>{results.length}</sup></h2>
          <div className="filters">
            <label>
              <svg width="18" height="18" viewBox="0 0 24 24" stroke="currentColor" strokeWidth="2" fill="none" aria-hidden><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/></svg>
              <input type="search" aria-label="Search products" placeholder="Search products" value={query} onChange={e => setQuery(e.target.value)} />
            </label>
            <select aria-label="Sort by" value={sort} onChange={e => setSort(e.target.value)}>
              <option value="">Sort by</option>
              <option value="low">Price: low to high</option>
              <option value="high">Price: high to low</option>
            </select>
          </div>
        </div>
        {categories.length > 0 && (
          <div className="chips" role="group" aria-label="Filter by category">
            <button className={`chip${active === '' ? ' is-active' : ''}`} aria-pressed={active === ''} onClick={() => setActive('')}>All</button>
            {categories.map((c) => (
              <button
                key={c.slug}
                className={`chip${active === c.slug ? ' is-active' : ''}`}
                aria-pressed={active === c.slug}
                onClick={() => setActive(c.slug)}
              >
                {c.name}
              </button>
            ))}
          </div>
        )}

        {state === 'empty' && (
          <div className="empty">
            <h3>The shop has no products yet</h3>
            <p>Load the demo catalogue: 24 products in five categories, a few of them low on stock.</p>
            <button className="btn" onClick={loadDemo} disabled={seeding}>
              {seeding ? 'Loading products…' : 'Load demo products'}
            </button>
          </div>
        )}
        {offline && <div className="preview-note">Offline preview &middot; Purchases unavailable <button onClick={() => window.location.reload()}>Retry</button></div>}
        {state !== 'empty' && (
          <div className="grid" aria-busy={state === 'loading'}>
            {!results.length && state !== 'loading' && <p>No products found.</p>}
            {results.map((p) => <SpecPlate key={p.sku} product={p} />)}
          </div>
        )}
      </section>
    </>
  )
}
