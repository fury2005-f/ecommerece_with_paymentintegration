import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { Link, useParams } from 'react-router-dom'
import anime from 'animejs'
import { api } from '../lib/api'
import { BANK_URL } from '../lib/links'
import { prefersReducedMotion } from '../lib/motion'
import type { Order, TimelineEntry } from '../lib/types'
import { clockTime, rupees, shortId } from '../lib/format'
import {
  LANES, LANE_LABEL, PHASE_LABEL, type Phase,
  eventTypeTone, phaseFromOrderStatus,
} from '../lib/pipeline'
import { OrderStatusTag, StateDot } from '../components/state'

const STEPS: Phase[] = ['created', 'reserved', 'payment', 'confirmed', 'fulfilled']
const STEP_LABEL: Partial<Record<Phase, string>> = {
  created: 'Placed',
  reserved: 'Reserved',
  payment: 'Payment',
  confirmed: 'Confirmed',
  fulfilled: 'Fulfilled',
}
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

  async function act(kind: 'cancel' | 'return' | 'retry') {
    setActing(true)
    setActionError(null)
    try {
      const run = { cancel: api.cancelOrder, return: api.returnOrder, retry: api.retryPayment }[kind]
      setOrder(await run(id))
      setTimeline(await api.timeline(id))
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
  // a cancelled/returned order gets a neutral track + the notice below; don't paint it all "done"
  const stepReached = cancelled || cancelling ? -1 : STEP_INDEX[phase]

  // motion: pop the current step as it advances; slide new timeline rows in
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
        <p><span className="mono">{id}</span> doesn't match any order. <Link to="/shop" className="hero__link">Back to the shop</Link>.</p>
      </div>
    )
  }
  if (!order) return <div className="page prose" aria-busy>Loading your order…</div>

  const account = order.bankAccountId ?? 'your bank account'
  const hadStockFailure = timeline.some((e) => e.eventType === 'InventoryReservationFailed')
  const hadPaymentFailure = timeline.some((e) => e.eventType === 'PaymentRecoveryFailed')

  // the one message this order needs right now, in plain words
  const notice = noticeFor()

  function noticeFor(): { tone: 'oxide' | 'brass' | 'signal'; title: string; body: ReactNode[] } | null {
    if (order!.status === 'CANCELLED') {
      const body: ReactNode[] = []
      if (hadStockFailure) body.push('One of the items went out of stock before payment, so the order couldn’t be completed.')
      else if (hadPaymentFailure) body.push('We couldn’t collect the payment, so the order was cancelled.')
      if (order!.refundedPaise > 0) body.push(<>{rupees(order!.refundedPaise)} was refunded to <span className="mono">{account}</span>.</>)
      body.push(<>Nothing more to do here. <Link to="/shop" className="hero__link">Browse the shop</Link> to place a new order.</>)
      return { tone: 'oxide', title: 'This order was cancelled.', body }
    }
    if (order!.status === 'RETURNED') {
      return {
        tone: 'oxide',
        title: 'This order was returned.',
        body: [
          <>{rupees(order!.refundedPaise)} was refunded to <span className="mono">{account}</span>.</>,
          <>Need something else? <Link to="/shop" className="hero__link">Browse the shop</Link>.</>,
        ],
      }
    }
    if (cancelling) {
      return {
        tone: 'brass',
        title: order!.status === 'RETURNING' ? 'Return in progress' : 'Cancellation in progress',
        body: [<>The refund to <span className="mono">{account}</span> is on its way. This page updates when it's done.</>],
      }
    }
    // the latest decline reason decides what the shopper can do about it
    const lastFailure = [...timeline].reverse().find((e) => e.eventType === 'PaymentFailed')
    if (recovering && lastFailure?.summary?.includes('insufficient_funds')) {
      return {
        tone: 'brass',
        title: 'Not enough money in your account.',
        body: [
          <><span className="mono">{account}</span> couldn't cover {rupees(order!.totalPaise)}. <a className="hero__link" href={BANK_URL}>Add money in the bank</a>, then try again.</>,
          order!.mine
            ? <button className="btn" disabled={acting} onClick={() => act('retry')}>{acting ? 'Trying…' : 'Try payment again'}</button>
            : 'Sign in with the account that placed this order to try again.',
          ...(actionError ? [<span role="alert">We couldn't do that: {actionError}</span>] : []),
          'Your items stay reserved for a limited time. After that the order is cancelled and nothing is charged.',
        ],
      }
    }
    if (recovering) {
      return {
        tone: 'brass',
        title: 'We’re retrying the payment.',
        body: [
          <>We couldn't take the payment from <span className="mono">{account}</span> (attempt {order!.paymentAttempt}). We'll try again automatically.</>,
          'Your items stay reserved while we try. If the payment still fails, the order is cancelled and this page will say so.',
        ],
      }
    }
    return null
  }

  return (
    <div className="page order">
      <header className="order__head">
        <div>
          <h1 className="order__title">{headline(order.status)}</h1>
          <p className="order__id">Order <span className="mono">{order.id}</span></p>
        </div>
        <div className="order__status">
          <OrderStatusTag status={order.status} />
        </div>
      </header>

      <ol ref={stepperRef} className={`stepper${cancelled ? ' stepper--cancelled' : ''}`} aria-label="Progress">
        {STEPS.map((s, i) => {
          const done = i < stepReached
          const current = i === stepReached && !cancelled
          const tone = done ? 'verdigris' : current ? (recovering ? 'brass' : 'signal') : 'neutral'
          const label = recovering && current ? PHASE_LABEL.recovering : (STEP_LABEL[s] ?? PHASE_LABEL[s])
          return (
            <li key={s} className={`step${done ? ' is-done' : ''}${current ? ' is-current' : ''}`} aria-current={current ? 'step' : undefined}>
              <StateDot tone={tone} size={12} pulse={current && recovering} />
              <span>{label}</span>
            </li>
          )
        })}
      </ol>

      {notice && (
        <div className={`order__notice order__notice--${notice.tone}`} role="status">
          <p className="order__notice-title">{notice.title}</p>
          {notice.body.map((b, i) => <div key={i}><p>{b}</p></div>)}
        </div>
      )}

      <div className="order__cols">
        <section className="order__timeline">
          <h2>What's happened</h2>
          <ul className="tl" ref={tlRef}>
            {timeline.map((e, i) => (
              <li key={i} className="tl__row">
                {e.summary ? (
                  <button className="tl__line tl__line--expandable" aria-expanded={open === i} onClick={() => setOpen(open === i ? null : i)}>
                    <StateDot tone={eventTypeTone(e.eventType)} size={9} />
                    <span className="tl__type">{friendly(e.eventType)}</span>
                    <span className="tl__time mono">{clockTime(e.at)}</span>
                    <span className="sr-only">{open === i ? 'Hide details' : 'Show details'}</span>
                  </button>
                ) : (
                  <div className="tl__line">
                    <StateDot tone={eventTypeTone(e.eventType)} size={9} />
                    <span className="tl__type">{friendly(e.eventType)}</span>
                    <span className="tl__time mono">{clockTime(e.at)}</span>
                  </div>
                )}
                {open === i && e.summary && <pre className="tl__payload mono">{prettifyJson(e.summary)}</pre>}
              </li>
            ))}
            {timeline.length === 0 && <li className="tl__empty">Waiting for the first update…</li>}
          </ul>

          <details className="activity">
            <summary>Technical activity log</summary>
            <div className="activity__body">
              <div>
                <p className="activity__note">Each service's events for this order, grouped by lane.</p>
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
              </div>
              <dl className="spec spec--stack">
                <div><dt>Trace</dt><dd className="mono">{shortId(order.traceId, 10)}</dd></div>
                <div><dt>Customer</dt><dd className="mono">{order.customerId}</dd></div>
                <div><dt>Payment attempt</dt><dd className="mono">{order.paymentAttempt}</dd></div>
                <div><dt>Saga state</dt><dd className="mono">{order.sagaState ?? '—'}</dd></div>
              </dl>
            </div>
          </details>
        </section>

        <aside className="order__facts">
          <h2>Order details</h2>
          <dl className="spec spec--stack">
            <div><dt>Total</dt><dd className="spec__price">{rupees(order.totalPaise)}</dd></div>
            {order.refundedPaise > 0 && (
              <div><dt>Refunded</dt><dd className="mono">{rupees(order.refundedPaise)}</dd></div>
            )}
            <div><dt>Pay from</dt><dd className="mono">{order.bankAccountId ?? '—'}</dd></div>
          </dl>

          <ul className="order__items">
            {order.items.map((it) => (
              <li key={it.sku}>
                <span className="mono">{it.sku}</span> × {it.qty}
                <span className="order__items-price mono">{rupees(it.unitPaise * it.qty)}</span>
              </li>
            ))}
          </ul>

          {order.mine && (CANCELABLE.has(order.status) || order.status === 'FULFILLED') && (
            <section className="order__panel" aria-labelledby="order-actions-h">
              <h2 className="order__panel-h" id="order-actions-h">
                {order.status === 'FULFILLED' ? 'Return this order' : 'Cancel this order'}
              </h2>
              <p>
                {order.status === 'FULFILLED'
                  ? 'The payment is credited back to your bank account.'
                  : order.status === 'CONFIRMED'
                    ? 'You’ve already paid, so the payment is credited back to your bank account.'
                    : 'You haven’t been charged yet, so this only cancels the order.'}
              </p>
              <div className="order__actions">
                {order.status === 'FULFILLED' ? (
                  <button className="btn btn--ghost" disabled={acting} onClick={() => act('return')}>
                    {acting ? 'Requesting return…' : 'Return order'}
                  </button>
                ) : (
                  <button className="btn btn--ghost" disabled={acting} onClick={() => act('cancel')}>
                    {acting ? 'Cancelling…' : 'Cancel order'}
                  </button>
                )}
              </div>
              {actionError && <p className="checkout__error" role="alert">We couldn't do that: {actionError}</p>}
            </section>
          )}

          <Link to="/systems" className="btn btn--ghost order__systems-link">See how the system works</Link>
        </aside>
      </div>
    </div>
  )
}

function headline(status: string): string {
  if (status === 'CANCELLED') return 'Order cancelled'
  if (status === 'RETURNED') return 'Order returned'
  if (status === 'FULFILLED') return 'Order fulfilled'
  return 'Your order'
}

/** Shopper-facing names for the events in the activity log. */
const EVENT_NAMES: Record<string, string> = {
  OrderCreated: 'Order placed',
  InventoryReserved: 'Items reserved',
  InventoryReleased: 'Items released',
  InventoryReservationFailed: 'Items out of stock',
  PaymentRequested: 'Payment requested',
  PaymentFailed: 'Payment didn’t go through',
  PaymentRecovered: 'Payment retried',
  PaymentRecoveryFailed: 'Payment couldn’t be collected',
  PaymentSucceeded: 'Payment received',
  RefundRequested: 'Refund requested',
  PaymentRefunded: 'Refund sent',
  OrderConfirmed: 'Order confirmed',
  OrderFulfilled: 'Order fulfilled',
  OrderReturned: 'Order returned',
  OrderCancelled: 'Order cancelled',
}
function friendly(eventType: string): string {
  return EVENT_NAMES[eventType] ?? eventType
}

function prettifyJson(s: string): string {
  try { return JSON.stringify(JSON.parse(s), null, 2) } catch { return s }
}
