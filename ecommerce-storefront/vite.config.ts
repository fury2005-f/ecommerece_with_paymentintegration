import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// The storefront talks to ecommerce-service. We proxy /api so the browser sees one origin
// (no CORS, and the httpOnly cartId cookie rides along). Standalone -> localhost:8082;
// in docker-compose -> ECOMMERCE_API_TARGET=http://ecommerce-service:8082.
const apiTarget = process.env.ECOMMERCE_API_TARGET || 'http://localhost:8082'
const bankTarget = process.env.BANK_API_TARGET || (
  new URL(apiTarget).hostname === 'ecommerce-service' ? 'http://bank-payment-service:8083' : 'http://localhost:8083'
)

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5174,
    host: true,
    proxy: {
      // The static bank console makes same-origin requests to the bank service.
      '^/accounts(?:/|$)': { target: bankTarget, changeOrigin: true },
      '/api': {
        target: apiTarget,
        changeOrigin: true,
        // SSE (/api/events/stream) must not be buffered
        configure: (proxy) => {
          proxy.on('proxyRes', (proxyRes) => {
            if (proxyRes.headers['content-type']?.includes('text/event-stream')) {
              proxyRes.headers['cache-control'] = 'no-cache, no-transform'
            }
          })
        },
      },
    },
  },
  build: { target: 'es2022' },
})
