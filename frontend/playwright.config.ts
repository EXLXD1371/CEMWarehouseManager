import { defineConfig, devices } from '@playwright/test'

const baseURL = `http://127.0.0.1:${process.env.FRONTEND_PORT || 9132}`

export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  use: { baseURL, trace: 'retain-on-failure', channel: 'msedge' },
  webServer: { command: 'npm run dev', url: `${baseURL}/login`, reuseExistingServer: !process.env.CI },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Edge'], viewport: { width: 1440, height: 1000 } } },
    { name: 'mobile', use: { ...devices['Desktop Edge'], viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true } },
    { name: 'landscape', use: { ...devices['Desktop Edge'], viewport: { width: 844, height: 390 }, isMobile: true, hasTouch: true } },
  ],
})
