import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

/**
 * Unit and component tests (Vitest, Testing Library), run with `npm test`: files named *.test.ts(x) under src, in a
 * simulated browser (jsdom). Kept apart from vite.config.ts, so the tests need neither the route generator nor the
 * Stripe key.
 */
export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['src/test/setup.ts'],
    restoreMocks: true,
  },
})
