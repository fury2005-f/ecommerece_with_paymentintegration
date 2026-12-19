import { Welcome } from './pages/Welcome'
import { Greeting } from './pages/Greeting'
import { useAuth } from './lib/auth'
import { hosted } from './lib/links'
import { Route, Routes, useLocation } from 'react-router-dom'
import { Nav } from './components/Nav'
import { Storefront } from './pages/Storefront'
import { Product } from './pages/Product'
import { CartPage } from './pages/Cart'
import { Checkout } from './pages/Checkout'
import { OrderTracking } from './pages/OrderTracking'
import { Account } from './pages/Account'
import { Apps } from './pages/Apps'
import { Systems } from './pages/Systems'

export function App() {
  const { pathname } = useLocation()

  const { user, loading } = useAuth()
  // ?open comes from the bank console and goes straight to the form
  if (pathname === '/') return location.search ? <Welcome /> : <Greeting><Welcome /></Greeting>
  // the app chooser is the front door to both apps: standalone, no shop nav or footer
  if (pathname === '/apps' || pathname === '/apps/') return <Apps />

  if (hosted && loading) return <main className="page prose" aria-busy>Checking your account...</main>
  if (hosted ? !user?.defaultBankAccountId : !sessionStorage.getItem('bankId')) return <Welcome />

  return (
    <>
      <Nav />
      <main>
        <Routes>
          <Route path="/shop" element={<Storefront />} />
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
          <span>Systems shows how every order moves through the backend, live.</span>
        </div>
      </footer>
    </>
  )
}
