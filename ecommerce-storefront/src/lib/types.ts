export type StockStatus = 'in_stock' | 'low' | 'out'

export interface Product {
  sku: string
  name: string
  description: string
  pricePaise: number
  categoryId: number | null
  imageUrl: string | null
  threeDModelUrl: string | null
  active: boolean
  available: number | null
  reserved: number | null
  stockStatus: StockStatus
}

export interface ProductList {
  content: Product[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface Category {
  id: number
  slug: string
  name: string
  description: string | null
}

export interface CartItem {
  sku: string
  name: string
  qty: number
  unitPaise: number
  lineTotalPaise: number
  available: number
}

export interface Cart {
  cartId: string
  items: CartItem[]
  totalPaise: number
}

export interface CheckoutResponse {
  orderId: string
  traceId: string
  status: string
}

export interface User {
  id: string
  email: string
  displayName: string
  defaultBankAccountId: string | null
}

export interface OrderSummary {
  id: string
  status: string
  totalPaise: number
  refundedPaise: number
  currency: string
  createdAt: string
  itemCount: number
  firstItemName: string | null
}

export interface AccountPreview {
  accountId: string
  found: boolean
  holderName: string | null
  balancePaise: number | null
  note: string | null
}

export interface OrderItem {
  sku: string
  qty: number
  unitPaise: number
}

export interface Order {
  id: string
  customerId: string
  bankAccountId: string | null
  status: string
  totalPaise: number
  refundedPaise: number
  currency: string
  traceId: string | null
  currentAttempt: number
  mine: boolean
  createdAt: string
  updatedAt: string
  sagaState: string | null
  sagaLastEvent: string | null
  paymentAttempt: number
  recoveringSince: string | null
  items: OrderItem[]
}

export interface TimelineEntry {
  direction: 'IN' | 'OUT'
  lane: 'order' | 'inventory' | 'payment' | 'recovery'
  eventType: string
  traceId: string | null
  summary: string | null
  at: string
}

export interface StreamEvent {
  traceId: string | null
  orderId: string | null
  eventType: string
  occurredAt: string
  lane: 'order' | 'inventory' | 'payment' | 'recovery'
  summary: string | null
}
