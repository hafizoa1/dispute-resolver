import { defineConfig } from '@playwright/test';

// Browser journeys against the real stack: React (Vite) -> Spring (demo profile) -> the
// Docker demo database. Nothing is mocked; the backend and database must already be
// running (see README, "Browser smoke tests").
//
// Every run labels the records it creates and removes them at the end, pass or fail
// (e2e/global-setup.ts, e2e/global-teardown.ts), so the demo inbox doesn't fill up.
//
// Uses the locally installed Google Chrome (channel "chrome"), so no browser download is
// needed. Override with E2E_BROWSER_CHANNEL (e.g. "chromium") or E2E_BASE_URL.
export default defineConfig({
  testDir: './e2e',
  testMatch: '*.e2e.ts',
  globalSetup: './e2e/global-setup.ts',
  globalTeardown: './e2e/global-teardown.ts',
  workers: 1,
  retries: 0,
  reporter: [['list']],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:5173',
    channel: process.env.E2E_BROWSER_CHANNEL ?? 'chrome',
    headless: true,
    trace: 'retain-on-failure',
  },
});
