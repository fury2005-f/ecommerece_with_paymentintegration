/* ───────────────────────────────────────────────────────────────
   Pipeline state — THE single source of truth.

   Every surface that shows order/payment state (nav badge, cart,
   checkout stepper, order tracking, the Systems swimlane) maps
   through here: raw string -> Phase -> Tone -> a CSS custom
   property. No component picks a colour itself.
   ─────────────────────────────────────────────────────────────── */

export type Tone = 'neutral' | 'signal' | 'brass' | 'verdigris' | 'oxide'

/** A canonical stage in an order's life, independent of which service named it. */
export type Phase =
  | 'created'      // order exists, nothing reserved yet
  | 'reserved'     // inventory held
  | 'payment'      // a charge is in flight
  | 'recovering'   // a charge failed; paysave is working it
  | 'confirmed'    // paid
  | 'fulfilled'    // shipped (simulated)
  | 'cancelling'   // owner asked to cancel/return; refund in flight
  | 'cancelled'    // terminal, unrecovered
  | 'returned'     // terminal, owner returned it and was refunded

/** Phase -> Tone. The ONLY mapping from meaning to visual weight. */
export const PHASE_TONE: Record<Phase, Tone> = {
  created: 'neutral',
  reserved: 'signal',
  payment: 'signal',
  recovering: 'brass',
  confirmed: 'verdigris',
  fulfilled: 'verdigris',
  cancelling: 'brass',
  cancelled: 'oxide',
  returned: 'oxide',
}

/** Human label for a phase. */
export const PHASE_LABEL: Record<Phase, string> = {
  created: 'Order placed',
  reserved: 'Inventory held',
  payment: 'Payment in progress',
  recovering: 'Recovering payment',
  confirmed: 'Confirmed',
  fulfilled: 'Fulfilled',
  cancelling: 'Refund in progress',
  cancelled: 'Cancelled',
  returned: 'Returned',
}

/** ecommerce-service order.status (and saga.state) -> Phase. */
export function phaseFromOrderStatus(status: string | null | undefined): Phase {
  switch ((status ?? '').toUpperCase()) {
    case 'PENDING': return 'created'
    case 'INVENTORY_RESERVED': return 'reserved'
    case 'PAYMENT_PENDING': return 'payment'
    case 'RECOVERING': return 'recovering'
    case 'CONFIRMED': return 'confirmed'
    case 'FULFILLED': return 'fulfilled'
    case 'CANCELLING':
    case 'RETURNING': return 'cancelling'
    case 'CANCELLED': return 'cancelled'
    case 'RETURNED': return 'returned'
    default: return 'created'
  }
}

/** Kafka event type (from SSE / the order timeline) -> Phase. */
export function phaseFromEventType(eventType: string | null | undefined): Phase {
  switch (eventType) {
    case 'OrderCreated': return 'created'
    case 'InventoryReserved': return 'reserved'
    case 'InventoryReleased':
    case 'InventoryReservationFailed': return 'cancelled'
    case 'PaymentRequested': return 'payment'
    case 'PaymentFailed': return 'recovering'
    case 'PaymentRecovered': return 'payment'
    case 'PaymentRecoveryFailed': return 'cancelled'
    case 'RefundRequested': return 'cancelling'
    case 'PaymentRefunded': return 'returned'
    case 'PaymentSucceeded':
    case 'OrderConfirmed': return 'confirmed'
    case 'OrderFulfilled': return 'fulfilled'
    case 'OrderReturned': return 'returned'
    case 'OrderCancelled': return 'cancelled'
    default: return 'created'
  }
}

/** The four swimlanes on the Systems page + the timeline. */
export type Lane = 'order' | 'inventory' | 'payment' | 'recovery'
export const LANES: Lane[] = ['order', 'inventory', 'payment', 'recovery']
export const LANE_LABEL: Record<Lane, string> = {
  order: 'Order',
  inventory: 'Inventory',
  payment: 'Payment',
  recovery: 'Recovery',
}
export function laneFromEventType(eventType: string | null | undefined): Lane {
  if (!eventType) return 'order'
  if (eventType.startsWith('Inventory')) return 'inventory'
  if (eventType.startsWith('PaymentRecover')) return 'recovery'
  if (eventType.startsWith('Payment')) return 'payment'
  return 'order'
}

/* -- meaning -> colour. The single hop from Tone to a CSS var. -- */
export const toneVar = (t: Tone) => `var(--tone-${t})`
export const toneWashVar = (t: Tone) => `var(--tone-${t}-wash)`

export const orderStatusTone = (status?: string | null): Tone => PHASE_TONE[phaseFromOrderStatus(status)]
export const eventTypeTone = (eventType?: string | null): Tone => PHASE_TONE[phaseFromEventType(eventType)]

/** Stock level -> the same tone vocabulary (in stock / low / out). */
export function stockTone(available: number): Tone {
  if (available <= 0) return 'oxide'
  if (available <= 2) return 'brass'
  return 'verdigris'
}
export function stockLabel(available: number): string {
  if (available <= 0) return 'Out of stock'
  if (available <= 2) return `Low stock · ${available} left`
  return 'In stock'
}
