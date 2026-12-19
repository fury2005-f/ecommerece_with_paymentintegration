import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import './styles/base.css'
import './styles/app.css'
import './styles/shop.css'
import { CartProvider } from './lib/cart'
import { AuthProvider } from './lib/auth'
import { App } from './App'
import './styles/dusk.css' // last: the theme layer overrides the files above

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <CartProvider>
          <App />
        </CartProvider>
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
)
