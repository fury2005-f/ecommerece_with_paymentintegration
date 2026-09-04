import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { api } from './api'
import type { Cart } from './types'

interface CartCtx {
  cart: Cart | null
  count: number
  loading: boolean
  bump: number // increments when an item is added — for micro-animations
  refresh: () => Promise<void>
  add: (sku: string, qty?: number) => Promise<void>
  setQty: (sku: string, qty: number) => Promise<void>
  remove: (sku: string) => Promise<void>
  clear: () => Promise<void>
}

const Ctx = createContext<CartCtx | null>(null)

export function CartProvider({ children }: { children: React.ReactNode }) {
  const [cart, setCart] = useState<Cart | null>(null)
  const [loading, setLoading] = useState(true)
  const [bump, setBump] = useState(0)
  const started = useRef(false)

  const refresh = useCallback(async () => {
    try {
      setCart(await api.cart())
    } catch {
      setCart({ cartId: '', items: [], totalPaise: 0 })
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    if (started.current) return
    started.current = true
    void refresh()
  }, [refresh])

  const add = useCallback(async (sku: string, qty = 1) => {
    setCart(await api.addToCart(sku, qty))
    setBump((b) => b + 1)
  }, [])
  const setQty = useCallback(async (sku: string, qty: number) => { setCart(await api.setQty(sku, qty)) }, [])
  const remove = useCallback(async (sku: string) => { setCart(await api.removeFromCart(sku)) }, [])
  const clear = useCallback(async () => { setCart(await api.clearCart()) }, [])

  const count = useMemo(() => (cart?.items ?? []).reduce((n, i) => n + i.qty, 0), [cart])

  const value: CartCtx = { cart, count, loading, bump, refresh, add, setQty, remove, clear }
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>
}

export function useCart(): CartCtx {
  const c = useContext(Ctx)
  if (!c) throw new Error('useCart outside CartProvider')
  return c
}
