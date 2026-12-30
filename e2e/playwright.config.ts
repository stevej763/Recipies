import { defineConfig } from '@playwright/test';

// Runs against a running app, by default the container from: docker compose -f compose.dev.yaml --profile app up
// Every test runs at the three widths the design was drawn for.
// The app serves one household, which every test empties first (tests/fixtures.ts), so tests run one at a time.
export default defineConfig({
  testDir: './tests',
  workers: 1,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.BASE_URL ?? 'http://localhost:8080',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'phone', use: { browserName: 'chromium', viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true } },
    { name: 'tablet', use: { browserName: 'chromium', viewport: { width: 820, height: 1180 }, hasTouch: true } },
    { name: 'browser', use: { browserName: 'chromium', viewport: { width: 1440, height: 900 } } },
  ],
});
