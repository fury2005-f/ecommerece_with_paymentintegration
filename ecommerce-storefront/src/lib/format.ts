/** Integer paise -> "₹1,23,456" (Indian grouping, no decimals for whole rupees). */
export function rupees(paise: number): string {
  const r = Math.round(paise / 100)
  return '₹' + r.toLocaleString('en-IN')
}

/** paise -> "₹1,234.50" when there's a paise remainder worth showing. */
export function rupeesExact(paise: number): string {
  const value = paise / 100
  return '₹' + value.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

export function shortId(id: string | null | undefined, head = 8): string {
  if (!id) return '—'
  return id.length <= head + 2 ? id : id.slice(0, head) + '…'
}

export function clockTime(iso: string): string {
  const d = new Date(iso)
  return d.toLocaleTimeString('en-GB', { hour12: false }) + '.' + String(d.getMilliseconds()).padStart(3, '0')
}

export function relTime(iso: string): string {
  const secs = Math.round((Date.now() - new Date(iso).getTime()) / 1000)
  if (secs < 5) return 'just now'
  if (secs < 60) return `${secs}s ago`
  if (secs < 3600) return `${Math.round(secs / 60)}m ago`
  return `${Math.round(secs / 3600)}h ago`
}
