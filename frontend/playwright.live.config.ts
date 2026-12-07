import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './e2e-live',
  workers: 1,
  use: {
    baseURL: process.env.APP_URL || 'http://127.0.0.1:9132',
    channel: 'msedge',
    viewport: { width: 1440, height: 1000 },
  },
})
