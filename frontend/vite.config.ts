/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

// In development the Spring Boot backend runs on 8080; /api is passed through to it,
// so the browser sees one address, as it will in production.
export default defineConfig({
  plugins: [
    react(),
    // A service worker keeps the app's own files on the phone, so the shopping list opens with no signal.
    // It never keeps /api answers: the list's own copy is in IndexedDB (src/offline/phone.ts). The web app
    // manifest and icons, for adding to a home screen, come at milestone 12.
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: 'script-defer',
      manifest: false,
      workbox: {
        globPatterns: ['**/*.{js,css,html,svg,woff2}'],
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/api\//],
        cleanupOutdatedCaches: true,
        // Take over the page that installed it, so the first visit already works with no signal afterwards.
        clientsClaim: true,
      },
    }),
  ],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/*.test.{ts,tsx}'],
  },
});
