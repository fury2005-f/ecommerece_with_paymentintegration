import type { ReactNode } from 'react'

/**
 * A blueprint line-drawing for a product. Every seeded SKU has its own silhouette
 * (mouse ≠ keyboard ≠ power bank); unknown SKUs fall back to a category shape, then a
 * generic box. `ELEC-HDPH-01` and `OUTD-LNTN-04` also get a 3D exploded view on their
 * product page; every other product uses this everywhere.
 *
 * `plain` drops the grid + frame + dimension line and just draws the object, centred and
 * heavier — for the large product-page stage, which supplies its own frame.
 */
export function ProductGlyph({ sku, className, plain = false }: { sku: string; className?: string; plain?: boolean }) {
  const jitter = [...sku].reduce((a, c) => (a * 33 + c.charCodeAt(0)) >>> 0, 5)
  const rot = plain ? 0 : -3 + (jitter % 6)

  return (
    <svg
      viewBox={plain ? '-70 -62 140 124' : '0 0 160 140'}
      className={className}
      width="100%"
      height="100%"
      preserveAspectRatio="xMidYMid meet"
      role="img"
      aria-label={sku}
    >
      {!plain && (
        <>
          <defs>
            <pattern id={`grid-${sku}`} width="10" height="10" patternUnits="userSpaceOnUse">
              <path d="M10 0H0V10" fill="none" stroke="var(--line-soft)" strokeWidth="0.5" />
            </pattern>
          </defs>
          <rect x="0.5" y="0.5" width="159" height="139" fill={`url(#grid-${sku})`} stroke="var(--line)" strokeWidth="1" />
        </>
      )}
      <g
        transform={plain ? `rotate(${rot})` : `translate(80 72) rotate(${rot})`}
        fill="none"
        stroke="var(--ink-45)"
        strokeWidth={plain ? 2.2 : 1.5}
        strokeLinejoin="round"
        strokeLinecap="round"
      >
        {shapeFor(sku)}
      </g>
      {!plain && (
        <>
          <path d="M18 124 H142" stroke="var(--signal)" strokeWidth="1" strokeDasharray="1 4" />
          <path d="M18 120 V128 M142 120 V128" stroke="var(--signal)" strokeWidth="1" />
        </>
      )}
    </svg>
  )
}

function shapeFor(sku: string): ReactNode {
  switch (sku) {
    // ── Electronics ───────────────────────────────────────────────
    case 'ELEC-HDPH-01': // over-ear headphones
      return <>
        <path d="M-38 4 A38 34 0 0 1 38 4" />
        <rect x="-50" y="0" width="18" height="30" rx="7" />
        <rect x="32" y="0" width="18" height="30" rx="7" />
      </>
    case 'ELEC-SPKR-02': // bookshelf speaker
      return <>
        <rect x="-24" y="-36" width="48" height="72" rx="8" />
        <circle cx="0" cy="-16" r="9" />
        <circle cx="0" cy="16" r="14" />
        <line x1="-9" y1="-34" x2="9" y2="-34" />
      </>
    case 'ELEC-WTCH-03': // smartwatch
      return <>
        <rect x="-17" y="-17" width="34" height="34" rx="9" />
        <path d="M-9 -17 v-14 h18 v14 M-9 17 v14 h18 v-14" />
        <line x1="17" y1="-4" x2="23" y2="-4" />
      </>
    case 'ELEC-EBUD-04': // earbuds + case
      return <>
        <rect x="-18" y="-6" width="36" height="26" rx="9" />
        <path d="M-18 4 h36" />
        <path d="M-9 -6 v-8 a4 4 0 0 1 8 0 v8" />
        <path d="M1 -6 v-8 a4 4 0 0 1 8 0 v8" />
      </>
    case 'ELEC-KEYB-05': // mechanical keyboard
      return <>
        <rect x="-48" y="-16" width="96" height="34" rx="5" />
        <path d="M-48 -6 h96 M-48 4 h96" />
        <path d="M-34 -16 v34 M-16 -16 v34 M2 -16 v34 M20 -16 v34 M36 -16 v34" />
        <rect x="-16" y="8" width="34" height="6" rx="2" />
      </>
    case 'ELEC-MOUS-06': // wireless mouse
      return <>
        <path d="M0 -28 c-16 0 -23 15 -23 30 c0 15 10 24 23 24 c13 0 23 -9 23 -24 c0 -15 -7 -30 -23 -30 Z" />
        <path d="M0 -28 v24" />
        <line x1="0" y1="-16" x2="0" y2="-6" />
      </>
    case 'ELEC-PWRB-07': // power bank
      return <>
        <rect x="-16" y="-32" width="32" height="64" rx="6" />
        <path d="M3 -16 l-11 13 h8 l-6 13 15 -17 h-8 z" />
        <circle cx="-7" cy="22" r="2" /><circle cx="0" cy="22" r="2" /><circle cx="7" cy="22" r="2" />
      </>

    // ── Home & Kitchen ────────────────────────────────────────────
    case 'HOME-MUG-01': // mug
      return <>
        <path d="M-16 -14 h30 v32 a6 6 0 0 1 -6 6 h-18 a6 6 0 0 1 -6 -6 z" />
        <path d="M14 -6 a12 12 0 0 1 0 24" />
        <path d="M-6 -26 c0 6 8 6 8 0 M4 -26 c0 6 8 6 8 0" />
      </>
    case 'HOME-KETL-02': // electric kettle
      return <>
        <path d="M-20 6 q0 -26 20 -26 q20 0 20 26 q0 16 -20 16 q-20 0 -20 -16 Z" />
        <path d="M14 -16 q16 -4 20 8" />
        <path d="M-12 -22 q12 -16 24 0" />
        <circle cx="0" cy="-22" r="3" />
        <path d="M-14 22 h28 v6 h-28 z" />
      </>
    case 'HOME-LAMP-03': // desk lamp
      return <>
        <path d="M-16 34 h32 M-10 34 q10 -5 20 0" />
        <path d="M0 30 L-9 -2 L10 -8" />
        <path d="M7 -8 L-9 -12 L-16 -30 L8 -24 Z" />
      </>
    case 'HOME-KNFE-04': // chef knife
      return <>
        <path d="M-42 6 L18 -9 L18 9 Z" />
        <rect x="18" y="-7" width="26" height="16" rx="4" />
        <circle cx="27" cy="1" r="1.6" /><circle cx="36" cy="1" r="1.6" />
      </>
    case 'HOME-BOTL-05': // insulated bottle
      return <>
        <path d="M-12 34 v-38 q0 -9 12 -13 q12 4 12 13 v38 a4 4 0 0 1 -4 4 h-16 a4 4 0 0 1 -4 -4 z" />
        <rect x="-7" y="-32" width="14" height="11" rx="2" />
      </>
    case 'HOME-BLNK-06': // folded throw blanket
      return <>
        <path d="M-28 -18 h48 l7 9 h-48 z M-30 -8 h48 l7 9 h-48 z M-32 2 h48 l7 9 h-48 z" />
        <path d="M-32 13 v7 M-23 13 v7 M-14 13 v7 M-5 13 v7 M4 13 v7" />
      </>

    // ── Apparel ───────────────────────────────────────────────────
    case 'APRL-TSHIRT-01': // t-shirt
      return <>
        <path d="M-26 -18 l14 -9 h24 l14 9 -8 14 -8 -3 v31 h-26 v-31 l-8 3 z" />
        <path d="M-6 -25 a10 7 0 0 0 12 0" />
      </>
    case 'APRL-HOOD-02': // hoodie
      return <>
        <path d="M-26 -12 l14 -12 h24 l14 12 -8 14 -8 -3 v33 h-26 v-33 l-8 3 z" />
        <path d="M-11 -24 q11 -11 22 0 q-7 9 -22 0 z" />
        <path d="M-9 8 h18 v14 h-18 z" />
        <path d="M-2 -14 v9 M2 -14 v9" />
      </>
    case 'APRL-CAP-03': // canvas cap
      return <>
        <path d="M-20 6 a20 20 0 0 1 40 0 z" />
        <path d="M18 6 q17 0 22 9 l-2 4 q-20 -7 -40 0" />
        <circle cx="0" cy="-14" r="2" />
      </>
    case 'APRL-SOCK-04': // socks
      return <>
        <path d="M-9 -24 h18 v28 q0 8 -9 12 l-15 9 q-10 5 -15 -6 q-5 -11 6 -15 l13 -6 q5 -3 5 -9 z" />
        <path d="M-9 -17 h18 M-9 -11 h18" />
      </>
    case 'APRL-JKT-05': // rain jacket
      return <>
        <path d="M-26 -16 l12 -9 h4 l6 6 6 -6 h4 l12 9 -6 13 -6 -2 v31 h-30 v-31 l-6 2 z" />
        <path d="M0 -19 v50" />
        <path d="M-18 9 h8 M10 9 h8" />
      </>

    // ── Outdoors ──────────────────────────────────────────────────
    case 'OUTD-TENT-01': // backpacking tent
      return <>
        <path d="M-36 22 L0 -28 L36 22 Z" />
        <path d="M0 -28 V22 M-14 22 q7 -20 14 -24" />
        <path d="M-36 22 l-9 7 M36 22 l9 7" />
      </>
    case 'OUTD-PACK-02': // backpack
      return <>
        <path d="M-19 -18 q0 -11 19 -11 q19 0 19 11 v37 a6 6 0 0 1 -6 6 h-26 a6 6 0 0 1 -6 -6 z" />
        <path d="M-15 -13 q15 -7 30 0" />
        <path d="M-10 7 h20 v15 h-20 z" />
        <path d="M-15 -23 q-9 11 -4 28 M15 -23 q9 11 4 28" />
      </>
    case 'OUTD-STOVE-03': // camp stove
      return <>
        <rect x="-13" y="6" width="26" height="26" rx="4" />
        <path d="M-11 6 q11 -15 22 0" />
        <path d="M0 -6 v-11 M-15 -15 l7 7 M15 -15 l-7 7 M-17 -6 h34" />
      </>
    case 'OUTD-LNTN-04': // rechargeable lantern
      return <>
        <path d="M-14 -20 h28 v32 h-28 z" />
        <ellipse cx="0" cy="-3" rx="10" ry="14" />
        <path d="M-14 -20 q14 -11 28 0 M-14 12 h28 v7 h-28 z" />
        <path d="M-8 -25 a8 6 0 0 1 16 0" />
      </>

    // ── Books ─────────────────────────────────────────────────────
    case 'BOOK-NOVL-01':
      return <>
        <path d="M-26 -30 h44 a6 6 0 0 1 6 6 v52 H-18 a8 8 0 0 1 -8 -8 z" />
        <path d="M-26 20 a8 8 0 0 1 8 -8 h44" />
        <path d="M-14 -18 h30 M-14 -8 h30" />
      </>
    case 'BOOK-TECH-02':
      return <>
        <path d="M-26 -30 h44 a6 6 0 0 1 6 6 v52 H-18 a8 8 0 0 1 -8 -8 z" />
        <path d="M-26 20 a8 8 0 0 1 8 -8 h44" />
        <path d="M8 -30 v16 l5 -4 5 4 v-16" />
        <path d="M-14 6 h22" />
      </>

    default:
      return categoryShape(sku.split('-')[0])
  }
}

function categoryShape(prefix: string): ReactNode {
  switch (prefix) {
    case 'ELEC': return <rect x="-26" y="-18" width="52" height="36" rx="6" />
    case 'HOME': return <path d="M-22 -22 h44 v40 a10 10 0 0 1 -10 10 h-24 a10 10 0 0 1 -10 -10 z" />
    case 'APRL': return <path d="M-26 -18 l14 -9 h24 l14 9 -8 14 -8 -3 v31 h-26 v-31 l-8 3 z" />
    case 'OUTD': return <path d="M-34 22 L0 -28 L34 22 Z" />
    case 'BOOK': return <path d="M-26 -30 h44 a6 6 0 0 1 6 6 v58 H-26 z M-26 22 a8 8 0 0 1 8 -8 h44" />
    default: return <rect x="-26" y="-26" width="52" height="52" rx="4" />
  }
}
