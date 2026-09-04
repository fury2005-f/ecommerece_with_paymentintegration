import type { CSSProperties } from 'react'
import { stockLabel, stockTone, toneVar } from '../lib/pipeline'

/** A 5-segment gauge — reads the same tone vocabulary as everything else. */
export function StockGauge({ available, showLabel = true }: { available: number | null; showLabel?: boolean }) {
  const n = available ?? 0
  const tone = stockTone(n)
  const filled = n <= 0 ? 0 : Math.min(5, Math.max(1, n >= 10 ? 5 : Math.ceil(n / 2)))
  return (
    <span className="stock-gauge" style={{ '--seg': toneVar(tone) } as CSSProperties}>
      <span className="stock-gauge__bars" aria-hidden>
        {[0, 1, 2, 3, 4].map((i) => (
          <span key={i} className={`stock-gauge__bar${i < filled ? ' is-filled' : ''}`} />
        ))}
      </span>
      {showLabel && <span className="stock-gauge__label">{stockLabel(n)}</span>}
    </span>
  )
}
