import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    host: '0.0.0.0',
    port: Number(process.env.FRONTEND_PORT || 9132),
    strictPort: true,
    proxy: { '/api': { target: process.env.API_TARGET || 'http://127.0.0.1:9131' } },
  },
  test: { environment: 'node', include: ['src/**/*.test.ts'] },
})
