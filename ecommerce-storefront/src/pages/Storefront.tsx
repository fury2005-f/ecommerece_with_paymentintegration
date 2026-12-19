import { useEffect, useLayoutEffect, useMemo, useRef, useState, type PointerEvent } from 'react'
import anime from 'animejs'
import { prefersReducedMotion } from '../lib/motion'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { Category, Product } from '../lib/types'
import { rupees } from '../lib/format'
import { useCart } from '../lib/cart'
import { ExplodedView } from '../components/ExplodedViewLazy'
import { SpecPlate } from '../components/SpecPlate'
import { Photo } from '../components/Photo'
import { preview, previewCategories } from '../lib/preview'

const HERO_SKU = 'ELEC-HDPH-01'
const SIDE_PICKS = ['OUTD-LNTN-04', 'ELEC-WTCH-03', 'OUTD-PACK-02', 'ELEC-SPKR-02']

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
  const [pick, setPick] = useState(0)
  const deck = useRef<HTMLElement>(null)

  // hero entrance, once per visit
  useLayoutEffect(() => {
    if (prefersReducedMotion()) return
    const q = (s: string) => deck.current!.querySelectorAll(s)
    const tl = anime.timeline({ easing: 'easeOutExpo', duration: 900 })
      .add({ targets: q('.deck__head > *'), translateY: [28, 0], opacity: [0, 1], delay: anime.stagger(90) })
      .add({ targets: q('.deck__side > *, .stage h1'), translateX: [-32, 0], opacity: [0, 1], delay: anime.stagger(80) }, 200)
      .add({ targets: q('.stage__bubbles i'), scale: [0, 1], opacity: [0, 1], delay: anime.stagger(90, { from: 'center' }), easing: 'easeOutBack' }, 300)
      .add({ targets: q('.stage__tag, .stage__3d, .stage__add, .strip > *'), translateY: [20, 0], opacity: [0, 1], delay: anime.stagger(60) }, 550)
    return () => tl.pause()
  }, [])

  function swap() {
    setPick(n => n + 1)
    if (!prefersReducedMotion()) anime({ targets: deck.current!.querySelector('.tile'), rotateY: [-90, 0], duration: 700, easing: 'easeOutCubic' })
  }

  // bubbles drift toward the pointer; CSS reads the two variables
  function drift(e: PointerEvent<HTMLDivElement>) {
    if (e.pointerType !== 'mouse') return
    const box = e.currentTarget.getBoundingClientRect()
    e.currentTarget.style.setProperty('--px', String((e.clientX - box.left) / box.width - .5))
    e.currentTarget.style.setProperty('--py', String((e.clientY - box.top) / box.height - .5))
  }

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
  const side = preview.find(p => p.sku === SIDE_PICKS[pick % SIDE_PICKS.length]) ?? preview[1]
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
      <section className="page deck" ref={deck}>
        <div className="deck__panel">
          <div className="deck__head">
            <span className="deck__brand">GLASSBOX</span>
            <span className="deck__num" aria-hidden>01</span>
            <p>Wireless headphones<br />by Glassbox<br /><br />40 mm drivers<br />Memory foam pads<br />Wired port</p>
            <p>Battery:<br />up to 30 hours<br /><br />Yoke:<br />machined aluminium</p>
          </div>
          <div className="deck__body">
            <div className="deck__side">
              <Link className="tile" to={'/p/' + side.sku}>
                <span className="tile__name">{side.name}</span>
                <Photo sku={side.sku} />
                <span className="dot-btn" aria-hidden>
                  <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="10" cy="10" r="6"/><path d="m15 15 5 5M10 7v6M7 10h6"/></svg>
                </span>
              </Link>
              <button className="refresh" onClick={swap}><span aria-hidden>&#8635;</span> Refresh</button>
            </div>
            <div className="stage" onPointerMove={drift}>
              <h1>{featured.name}</h1>
              <div className="stage__bubbles" aria-hidden><i /><i /><i /><i /><i /><i /></div>
              {model ? <ExplodedView className="model" fallback={<img src="/aurora.png" alt="Aurora headphones" />} />
                : <img src="/aurora.png" alt="Graphite Aurora wireless headphones" />}
              <Link className="stage__tag" to={'/p/' + featured.sku}><b>{rupees(featured.pricePaise)}</b> View details <i aria-hidden /></Link>
              <button className="stage__3d" aria-pressed={model} onClick={() => setModel(!model)}>{model ? 'View photo' : 'View in 3D'}</button>
              {hero && !offline && (
                <button className="stage__add" onClick={buy} disabled={!hero.available || feedback === 'Adding...'}>
                  <span>{!hero.available ? 'Out of stock' : feedback || 'Add to cart'}</span><i aria-hidden>+</i>
                </button>
              )}
            </div>
          </div>
        </div>
        <a className="strip" href="#catalog">
          <span className="strip__thumb"><img src="/aurora.png" alt="" /></span>
          <span className="strip__title">New &middot; Aurora<br />set 26 &#8599;</span>
          <span className="strip__note">Hot drop<br />by Glassbox</span>
          <span className="strip__note">Shop the<br />collection</span>
          <span className="strip__go" aria-hidden>&#8599;</span>
        </a>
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
