import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import anime from 'animejs'
import { api } from '../lib/api'
import { prefersReducedMotion } from '../lib/motion'
import type { Order, TimelineEntry } from '../lib/types'
import { clockTime, rupees, shortId } from '../lib/format'
import {
  LANES, LANE_LABEL, PHASE_LABEL, type Phase,
  eventTypeTone, phaseFromOrderStatus,
} from '../lib/pipeline'
import { OrderStatusTag, StateDot } from '../components/state'

const STEPS: Phase[] = ['created', 'reserved', 'payment', 'confirmed', 'fulfilled']
const STEP_INDEX: Record<Phase, number> = {
  created: 0, reserved: 1, payment: 2, recovering: 2, confirmed: 3, fulfilled: 4,
  cancelling: 5, cancelled: 5, returned: 5,
}
const CANCELABLE = new Set(['PENDING', 'INVENTORY_RESERVED', 'PAYMENT_PENDING', 'RECOVERING', 'CONFIRMED'])
const TERMINAL = new Set(['FULFILLED', 'CANCELLED', 'RETURNED'])

export function OrderTracking() {
  const { id = '' } = useParams()
  const [order, setOrder] = useState<Order | null>(null)
  const [timeline, setTimeline] = useState<TimelineEntry[]>([])
  const [missing, setMissing] = useState(false)
  const [open, setOpen] = useState<number | null>(null)
  const [acting, setActing] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const timerRef = useRef<ReturnType<typeof setTimeout>>(undefined)

  useEffect(() => {
    let stop = false
    const poll = async () => {
      try {
        const [o, t] = await Promise.all([api.order(id), api.timeline(id)])
        if (stop) return
        setOrder(o)
        setTimeline(t)
        if (!TERMINAL.has(o.status)) timerRef.current = setTimeout(poll, 1400)
      } catch {
        if (!stop) setMissing(true)
      }
    }
    void poll()
    return () => { stop = true; clearTimeout(timerRef.current) }
  }, [id])

  async function act(kind: 'cancel' | 'return') {
    setActing(true)
    setActionError(null)
    try {
      setOrder(kind === 'cancel' ? await api.cancelOrder(id) : await api.returnOrder(id))
    } catch (e) {
      setActionError((e as Error).message)
    } finally {
      setActing(false)
    }
  }

  const phase = useMemo(() => phaseFromOrderStatus(order?.status), [order])
  const recovering = phase === 'recovering'
  const cancelling = phase === 'cancelling'
  const cancelled = phase === 'cancelled' || phase === 'returned'
  // a cancelled/returned order gets a neutral stepper + the banner below; don't paint it all "done"
  const stepReached = cancelled || cancelling ? -1 : STEP_INDEX[phase]

  // motion: pop the step segment as it becomes current; slide new timeline rows in
  const stepperRef = useRef<HTMLOListElement>(null)
  const tlRef = useRef<HTMLUListElement>(null)
  const prevStep = useRef(stepReached)
  const prevCount = useRef(0)

  useEffect(() => {
    if (stepReached > prevStep.current && !prefersReducedMotion()) {
      const dot = stepperRef.current?.querySelector('.step.is-current .state-dot')
        ?? stepperRef.current?.querySelector('.step.is-current')
      if (dot) anime({ targets: dot, scale: [0.9, 1.06, 1], duration: 360, easing: 'easeOutQuad' })
    }
    prevStep.current = stepReached
  }, [stepReached])

  useEffect(() => {
    const n = timeline.length - prevCount.current
    if (n > 0 && prevCount.current > 0 && tlRef.current && !prefersReducedMotion()) {
      const rows = Array.from(tlRef.current.children)
      anime({
        targets: rows.slice(-n),
        opacity: [0, 1],
        translateX: [-6, 0],
        duration: 240,
        delay: anime.stagger(28),
        easing: 'easeOutQuad',
      })
    }
    prevCount.current = timeline.length
  }, [timeline.length])

  if (missing) {
    return (
      <div className="page prose">
        <h2>Order not found</h2>
        <p><span className="mono">{id}</span> isn't here. <Link to="/" className="hero__link">Back to the shop</Link>.</p>
      </div>
    )
  }
  if (!order) return <div className="page prose" aria-busy>Loading order…</div>

  return (
    <div className="page order">
      <header className="order__head">
        <div>
          <p className="eyebrow">Order</p>
          <h1 className="mono order__id">{order.id}</h1>
        </div>
        <div className="order__status">
          <OrderStatusTag status={order.status} />
          <span className="order__trace mono">trace {shortId(order.traceId, 10)}</span>
        </div>
      </header>

      <ol ref={stepperRef} className={`stepper${cancelled ? ' stepper--cancelled' : ''}`}>
        {STEPS.map((s, i) => {
          const done = i < stepReached
          const current = i === stepReached && !cancelled
          const tone = done ? 'verdigris' : current ? (recovering ? 'brass' : 'signal') : 'neutral'
          return (
            <li key={s} className={`step${done ? ' is-done' : ''}${current ? ' is-current' : ''}`}>
              <StateDot tone={tone} pulse={current && recovering} />
              <span className="step__label">{recovering && current ? PHASE_LABEL.recovering : PHASE_LABEL[s]}</span>
            </li>
          )
        })}
      </ol>

      {order.status === 'CANCELLED' && (
        <p className="order__cancelled">
          {order.refundedPaise > 0
            ? <>This order was cancelled. {rupees(order.refundedPaise)} was credited back to <span className="mono">{order.bankAccountId}</span>.</>
            : <>This order was cancelled.</>}
        </p>
      )}
      {order.status === 'RETURNED' && (
        <p className="order__cancelled">
          This order was returned. {rupees(order.refundedPaise)} was credited back to <span className="mono">{order.bankAccountId}</span>.
        </p>
      )}
      {cancelling && (
        <p className="order__recovering">
          {order.status === 'RETURNING' ? 'Return' : 'Cancellation'} requested — the bank is crediting the charge back to{' '}
          <span className="mono">{order.bankAccountId}</span>.
        </p>
      )}
      {recovering && (
        <p className="order__recovering">
          The charge to <span className="mono">{order.bankAccountId}</span> failed. paysave is running its
          recovery workflow — attempt {order.paymentAttempt}. Inventory is held, not released.
        </p>
      )}

      <section className="order__lanes" aria-label="Event lanes for this order">
        {LANES.map((lane) => {
          const evs = timeline.filter((e) => e.lane === lane)
          return (
            <div key={lane} className="lane">
              <span className="lane__name">{LANE_LABEL[lane]}</span>
              <div className="lane__track">
                {evs.length === 0 && <span className="lane__idle" aria-hidden />}
                {evs.map((e, i) => (
                  <span key={i} className="lane__node" title={`${e.eventType} · ${clockTime(e.at)}`}>
                    <StateDot tone={eventTypeTone(e.eventType)} size={11} pulse={e.eventType === 'PaymentFailed'} />
                  </span>
                ))}
              </div>
            </div>
          )
        })}
      </section>

      <div className="order__cols">
        <section className="order__timeline">
          <h2>Timeline</h2>
          <ul className="tl" ref={tlRef}>
            {timeline.map((e, i) => (
              <li key={i} className={`tl__row tl__row--${e.direction.toLowerCase()}`}>
                <button className="tl__line" onClick={() => setOpen(open === i ? null : i)}>
                  <StateDot tone={eventTypeTone(e.eventType)} size={9} />
                  <span className="tl__type mono">{e.eventType}</span>
                  <span className="tl__dir mono">{e.direction === 'OUT' ? 'produced' : 'consumed'}</span>
                  <span className="tl__time mono">{clockTime(e.at)}</span>
                </button>
                {open === i && e.summary && <pre className="tl__payload mono">{prettifyJson(e.summary)}</pre>}
              </li>
            ))}
            {timeline.length === 0 && <li className="tl__empty">Waiting for the first event…</li>}
          </ul>
        </section>

        <aside className="order__facts">
          <h2>Details</h2>
          <dl className="spec spec--stack">
            <div><dt>Total</dt><dd className="spec__price">{rupees(order.totalPaise)}</dd></div>
            {order.refundedPaise > 0 && (
              <div><dt>Refunded</dt><dd className="mono">{rupees(order.refundedPaise)}</dd></div>
            )}
            <div><dt>Pay from</dt><dd className="mono">{order.bankAccountId ?? '—'}</dd></div>
            <div><dt>Customer</dt><dd className="mono">{order.customerId}</dd></div>
            <div><dt>Payment attempt</dt><dd className="mono">{order.paymentAttempt}</dd></div>
            <div><dt>Saga state</dt><dd className="mono">{order.sagaState ?? '—'}</dd></div>
          </dl>

          {order.mine && (CANCELABLE.has(order.status) || order.status === 'FULFILLED') && (
            <div className="order__actions">
              {order.status === 'FULFILLED' ? (
                <button className="btn btn--ghost" disabled={acting} onClick={() => act('return')}>
                  {acting ? 'Requesting…' : 'Return order'}
                </button>
              ) : (
                <button className="btn btn--ghost" disabled={acting} onClick={() => act('cancel')}>
                  {acting ? 'Cancelling…' : 'Cancel order'}
                </button>
              )}
              <span className="field__hint">
                {order.status === 'FULFILLED'
                  ? 'The charge is credited back to your bank account.'
                  : order.status === 'CONFIRMED'
                    ? 'Paid — the charge is credited back to your bank account.'
                    : 'Not charged yet — this just cancels the order.'}
              </span>
              {actionError && <p className="checkout__error">{actionError}</p>}
            </div>
          )}

          <ul className="order__items">
            {order.items.map((it) => (
              <li key={it.sku}>
                <span className="mono">{it.sku}</span> × {it.qty}
                <span className="order__items-price mono">{rupees(it.unitPaise * it.qty)}</span>
              </li>
            ))}
          </ul>
          <Link to="/systems" className="btn btn--ghost order__systems-link">See the whole system</Link>
        </aside>
      </div>
    </div>
  )
}

function prettifyJson(s: string): string {
  try { return JSON.stringify(JSON.parse(s), null, 2) } catch { return s }
}
