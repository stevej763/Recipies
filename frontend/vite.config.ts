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
    // It never keeps /api answers: the list's own copy is in IndexedDB (src/offline/phone.ts).
    // The manifest lets Android and iPhone add the app to the home screen and open it in its own window.
    // iPhone reads its icon from <link rel="apple-touch-icon"> in index.html instead.
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: 'script-defer',
      manifest: {
        id: '/',
        name: 'Recipes',
        short_name: 'Recipes',
        description: 'Meals cooked and to cook, and the shopping list for them.',
        lang: 'en-GB',
        start_url: '/',
        scope: '/',
        display: 'standalone',
        // White, as the pages are, so the splash screen and title bar match the app.
        background_color: '#FFFFFF',
        theme_color: '#FFFFFF',
        // Each picture fills its square and keeps the plate inside the middle circle, so it serves as is
        // and as Android's maskable icon. Drawn in public/icon.svg, rendered by tools/app-icon/render.mjs.
        icons: [
          { src: '/icon-192.png', sizes: '192x192', type: 'image/png', purpose: 'any' },
          { src: '/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
          { src: '/icon-192.png', sizes: '192x192', type: 'image/png', purpose: 'maskable' },
          { src: '/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
      includeAssets: ['apple-touch-icon.png'],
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
