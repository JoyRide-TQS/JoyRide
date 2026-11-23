import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'
import { tanstackRouter } from '@tanstack/router-plugin/vite'
import tailwindcss from '@tailwindcss/vite'

/**
 * Stripe's publishable key (pk_test_..., public by design: it only lets the browser show Stripe's card form). It is
 * STRIPE_PUBLIC_KEY in projI/.env, shared with Docker Compose, or in the environment (the Docker image's build
 * argument). Only this one variable is read from there. Anything that is not a publishable key stops the build, so a
 * secret key put there by mistake never ends up in the JavaScript sent to every browser.
 */
function stripePublishableKey(mode: string): string {
  const { STRIPE_PUBLIC_KEY: key = '' } = loadEnv(mode, '..', 'STRIPE_PUBLIC_KEY')
  if (key !== '' && !key.startsWith('pk_')) {
    throw new Error('STRIPE_PUBLIC_KEY must be a Stripe publishable key (pk_test_...), never a secret key.')
  }
  return key
}

// https://vite.dev/config/
export default defineConfig(({ mode }) => ({
  plugins: [
    tanstackRouter({ target: 'react', autoCodeSplitting: true }),
    react(),
    tailwindcss(),
  ],
  define: {
    'import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY': JSON.stringify(stripePublishableKey(mode)),
  },
  server: {
    port: 3000,
  },
}))
