/* Shared state rendering. Every pipeline-state indicator in the app is one of these —
   they are the only components that turn a Phase/Tone into pixels, so the four state
   colours can't drift between the nav, cart, checkout, order tracking and Systems. */
import type { CSSProperties } from 'react'
import {
  PHASE_LABEL, PHASE_TONE, type Phase, type Tone,
  phaseFromEventType, phaseFromOrderStatus, toneVar, toneWashVar,
} from '../lib/pipeline'

type ToneStyle = CSSProperties & Record<'--dot' | '--wash', string>

function toneStyle(tone: Tone): ToneStyle {
  return { '--dot': toneVar(tone), '--wash': toneWashVar(tone) } as ToneStyle
}

export function StateDot({ tone, size = 10, pulse = false, title }:
  { tone: Tone; size?: number; pulse?: boolean; title?: string }) {
  return (
    <span
      className={`state-dot${pulse ? ' state-dot--pulse' : ''}`}
      style={{ ...toneStyle(tone), width: size, height: size }}
      title={title}
      aria-hidden={!title}
    />
  )
}

export function StateTag({ phase, children }: { phase: Phase; children?: React.ReactNode }) {
  const tone = PHASE_TONE[phase]
  return (
    <span className="state-tag" style={toneStyle(tone)}>
      <StateDot tone={tone} size={7} pulse={phase === 'recovering'} />
      {children ?? PHASE_LABEL[phase]}
    </span>
  )
}

export function OrderStatusTag({ status }: { status?: string | null }) {
  return <StateTag phase={phaseFromOrderStatus(status)} />
}

export function EventTypeDot({ eventType, pulse }: { eventType: string; pulse?: boolean }) {
  const tone = PHASE_TONE[phaseFromEventType(eventType)]
  return <StateDot tone={tone} pulse={pulse} title={eventType} />
}
