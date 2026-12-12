import { hosted } from '../lib/links'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import anime from 'animejs'
import { useEventStream } from '../lib/useEventStream'
import { prefersReducedMotion } from '../lib/motion'
import type { StreamEvent } from '../lib/types'
import { clockTime, shortId } from '../lib/format'
import {
  LANES, LANE_LABEL, PHASE_LABEL, PHASE_TONE, type Phase,
  eventTypeTone, laneFromEventType, phaseFromEventType, toneVar,
} from '../lib/pipeline'
import { StateDot } from '../components/state'

interface Trace {
  traceId: string
  orderId: string | null
  events: StreamEvent[]
  t0: number
  t1: number
}

const LEGEND: { phase: Phase; blurb: string }[] = [
  { phase: 'reserved', blurb: 'moving — order placed, inventory held, charge in flight' },
  { phase: 'recovering', blurb: 'a charge failed; paysave is working the recovery' },
  { phase: 'confirmed', blurb: 'paid and confirmed / fulfilled' },
  { phase: 'cancelled', blurb: 'terminal — recovery gave up, order cancelled' },
]

export function Systems() {
  const { events, connected } = useEventStream()
  const [onlyTrouble, setOnlyTrouble] = useState(false)

  const traces = useMemo<Trace[]>(() => {
    const byId = new Map<string, Trace>()
    for (const e of events) {
      const key = e.traceId ?? e.orderId ?? 'untraced'
      let tr = byId.get(key)
      const ts = Date.parse(e.occurredAt) || Date.now()
      if (!tr) {
        tr = { traceId: key, orderId: e.orderId, events: [], t0: ts, t1: ts }
        byId.set(key, tr)
      }
      tr.events.push(e)
      tr.orderId ??= e.orderId
      tr.t0 = Math.min(tr.t0, ts)
      tr.t1 = Math.max(tr.t1, ts)
    }
    let list = [...byId.values()].sort((a, b) => b.t1 - a.t1)
    if (onlyTrouble) {
      list = list.filter((t) => t.events.some((e) => e.eventType.startsWith('PaymentFailed') || e.eventType.startsWith('PaymentRecover') || e.eventType === 'OrderCancelled' || e.eventType === 'OrderReturned'))
    }
    return list
  }, [events, onlyTrouble])

  return (
    <div className="page systems">
      <header className="systems__head">
        <div>
          <h1>The machine, in the open</h1>
          <p className="systems__lede">
            {hosted ? "Your demo order activity, refreshed every 15 seconds." : <>Every message on the Kafka bus, as it happens — <span className="mono">order-events</span>,{' '}
            <span className="mono">inventory-events</span>, <span className="mono">payment-events</span>,{' '}
            <span className="mono">recovery-events</span> — grouped by the trace id that follows one
            order across all three services. Place an order on the{' '}
            <Link to="/shop" className="hero__link">shop</Link> and watch it cross the lanes.</>}
          </p>
        </div>
        <div className="systems__status">
          <span className={`conn${connected ? ' conn--on' : ''}`}>
            <StateDot tone={connected ? 'verdigris' : 'oxide'} pulse={connected} />
            {connected ? 'connected' : 'reconnecting…'}
          </span>
          <span className="mono systems__count">{events.length} events</span>
          <label className="systems__toggle">
            <input type="checkbox" checked={onlyTrouble} onChange={(e) => setOnlyTrouble(e.target.checked)} />
            failures &amp; recovery only
          </label>
        </div>
      </header>

      <div className="legend">
        {LEGEND.map((l) => (
          <span key={l.phase} className="legend__item">
            <StateDot tone={PHASE_TONE[l.phase]} size={9} />
            <b>{PHASE_LABEL[l.phase]}</b>
            <span className="legend__blurb">{l.blurb}</span>
          </span>
        ))}
      </div>

      {traces.length === 0 && (
        <div className="empty">
          <h3>{connected ? 'Nothing on the bus yet' : 'Not connected to the event stream'}</h3>
          <p>{connected
            ? 'Place an order and it will scroll in here in real time.'
            : <>Is <span className="mono">ecommerce-service</span> up on :8082?</>}</p>
        </div>
      )}

      <div className="traces">
        {traces.map((tr) => <TraceRow key={tr.traceId} trace={tr} />)}
      </div>
    </div>
  )
}

function TraceRow({ trace }: { trace: Trace }) {
  const [selected, setSelected] = useState<StreamEvent | null>(null)
  const rowRef = useRef<HTMLDivElement>(null)
  const prevCount = useRef(0)

  const span = Math.max(1, trace.t1 - trace.t0)
  const pos = (e: StreamEvent) => {
    const ts = Date.parse(e.occurredAt) || trace.t0
    return span < 1500 ? 50 : ((ts - trace.t0) / span) * 92 + 4
  }

  useEffect(() => {
    if (!rowRef.current) return
    const nodes = rowRef.current.querySelectorAll('.tnode')
    const fresh = Array.from(nodes).slice(prevCount.current)
    if (fresh.length && !prefersReducedMotion()) {
      anime({ targets: fresh, scale: [0, 1], opacity: [0, 1], duration: 300, easing: 'easeOutBack' })
    }
    prevCount.current = nodes.length
  }, [trace.events.length])

  const failed = trace.events.some((e) => e.eventType === 'PaymentFailed')
  const recovered = trace.events.some((e) => e.eventType === 'PaymentRecovered' || e.eventType === 'OrderConfirmed')
  const cancelled = trace.events.some((e) => e.eventType === 'OrderCancelled')
  const returned = trace.events.some((e) => e.eventType === 'OrderReturned')

  return (
    <div className={`trace${failed ? ' trace--had-failure' : ''}`} ref={rowRef}>
      <div className="trace__meta">
        <span className="mono trace__id">{shortId(trace.traceId, 12)}</span>
        {trace.orderId && (
          <Link to={`/orders/${trace.orderId}`} className="mono trace__order">{trace.orderId}</Link>
        )}
        {returned && <span className="trace__flag" style={{ color: toneVar('oxide') }}>returned</span>}
        {failed && !recovered && !cancelled && <span className="trace__flag" style={{ color: toneVar('brass') }}>recovering</span>}
        {failed && recovered && !cancelled && !returned && <span className="trace__flag" style={{ color: toneVar('verdigris') }}>recovered</span>}
        {cancelled && <span className="trace__flag" style={{ color: toneVar('oxide') }}>cancelled</span>}
        <span className="trace__dur mono">{Math.round(span / 100) / 10}s</span>
      </div>

      <div className="trace__lanes">
        {LANES.map((lane) => {
          const evs = trace.events.filter((e) => laneFromEventType(e.eventType) === lane)
          return (
            <div key={lane} className="tlane">
              <span className="tlane__label">{LANE_LABEL[lane]}</span>
              <div className="tlane__track">
                <span className="tlane__rule" aria-hidden />
                {evs.map((e, i) => {
                  const last = trace.events[trace.events.length - 1] === e
                  return (
                    <button
                      key={i}
                      className="tnode"
                      style={{ left: `${pos(e)}%` }}
                      title={`${e.eventType} · ${clockTime(e.occurredAt)}`}
                      onClick={() => setSelected(e)}
                    >
                      <StateDot tone={eventTypeTone(e.eventType)} size={13} pulse={last || e.eventType === 'PaymentFailed'} />
                    </button>
                  )
                })}
              </div>
            </div>
          )
        })}
      </div>

      {selected && (
        <div className="envelope" role="region" aria-label="Event detail">
          <div className="envelope__bar">
            <StateDot tone={eventTypeTone(selected.eventType)} size={10} />
            <span className="mono envelope__type">{selected.eventType}</span>
            <span className="mono envelope__lane">{PHASE_LABEL[phaseFromEventType(selected.eventType)]}</span>
            <span className="mono envelope__time">{clockTime(selected.occurredAt)}</span>
            <button className="envelope__close" onClick={() => setSelected(null)} aria-label="Close">×</button>
          </div>
          <pre className="envelope__body mono">{fmt(selected)}</pre>
        </div>
      )}
    </div>
  )
}

function fmt(e: StreamEvent): string {
  let payload: unknown = e.summary
  try { payload = e.summary ? JSON.parse(e.summary) : null } catch { /* keep string */ }
  return JSON.stringify(
    { eventType: e.eventType, traceId: e.traceId, orderId: e.orderId, occurredAt: e.occurredAt, payload },
    null, 2,
  )
}
