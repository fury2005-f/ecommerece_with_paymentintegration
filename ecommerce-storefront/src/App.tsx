import { Route, Routes } from 'react-router-dom'
import { Nav } from './components/Nav'
import { Storefront } from './pages/Storefront'
import { Product } from './pages/Product'
import { CartPage } from './pages/Cart'
import { Checkout } from './pages/Checkout'
import { OrderTracking } from './pages/OrderTracking'
import { Account } from './pages/Account'
import { Systems } from './pages/Systems'

export function App() {
  return (
    <>
      <Nav />
      <main>
        <Routes>
          <Route path="/" element={<Storefront />} />
          <Route path="/p/:sku" element={<Product />} />
          <Route path="/cart" element={<CartPage />} />
          <Route path="/checkout" element={<Checkout />} />
          <Route path="/orders/:id" element={<OrderTracking />} />
          <Route path="/account" element={<Account />} />
          <Route path="/systems" element={<Systems />} />
          <Route path="*" element={<div className="page prose"><h2>Not found</h2><p>That page isn't here.</p></div>} />
        </Routes>
      </main>
      <footer className="foot">
        <div className="page foot__inner">
          <span>GLASSBOX — a demo storefront for an event-driven system.</span>
          <span className="mono">catalog · cart · checkout saga · payment rail · recovery</span>
        </div>
      </footer>
    </>
  )
}
