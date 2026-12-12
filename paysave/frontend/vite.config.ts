import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    // host:true lets the dev server be reached from outside its container.
    host: true,
    proxy: {
      '/api': {
        // Standalone: localhost:8081. In docker-compose, PAYSAVE_API_TARGET=http://paysave-backend:8081.
        target: process.env.PAYSAVE_API_TARGET || 'http://localhost:8081',
        changeOrigin: true,
      },
    },
  },
})
