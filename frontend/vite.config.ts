import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  // The browser calls /api on the same origin, so no CORS setup is needed.
  server: { proxy: { '/api': 'http://localhost:8080' } },
})
