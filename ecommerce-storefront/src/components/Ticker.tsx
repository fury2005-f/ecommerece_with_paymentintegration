import { useEffect, useRef } from 'react'

/**
 * A number that slides in from below when it goes up, from above when it goes down.
 * Motion answers the +/- press — nothing animates on first render.
 */
export function Ticker({ value, className }: { value: number; className?: string }) {
  const prev = useRef(value)
  const dir = value > prev.current ? 'up' : value < prev.current ? 'down' : 'same'
  useEffect(() => { prev.current = value }, [value])
  return (
    <span className={`ticker${className ? ' ' + className : ''}`} aria-live="polite">
      <span key={value} className={`ticker__v ticker__v--${dir}`}>{value}</span>
    </span>
  )
}
