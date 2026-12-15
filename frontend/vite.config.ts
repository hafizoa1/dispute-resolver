import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// /api goes to Spring through the dev proxy, so the browser only ever talks to Vite
// (same origin, no CORS). 127.0.0.1 rather than "localhost": the demo profile binds
// Spring to IPv4 loopback only, and Node may resolve "localhost" to IPv6 (::1) first.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://127.0.0.1:8080',
    },
  },
});
