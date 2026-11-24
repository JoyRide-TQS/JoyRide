import { type Appearance, loadStripe, type Stripe } from '@stripe/stripe-js'

/** Stripe's publishable key, from STRIPE_PUBLIC_KEY at build time (see vite.config.ts); empty when not set. */
const PUBLISHABLE_KEY: string = import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY ?? ''

/**
 * Stripe.js, loaded from js.stripe.com the first time the payment page opens (allowed by the Content Security
 * Policy). Null when no publishable key was set, so the page can say card payments are not set up.
 */
export const stripePromise: Promise<Stripe | null> | null = PUBLISHABLE_KEY ? loadStripe(PUBLISHABLE_KEY) : null

/** A test-mode key: Stripe accepts only its test cards, and no money moves. */
export const isStripeTestMode = PUBLISHABLE_KEY.startsWith('pk_test_')

/** The fake payment gateway (joyride.payments.gateway=fake) starts payments Stripe does not know. */
export function isFakePayment(clientSecret: string): boolean {
  return clientSecret.startsWith('pi_fake_')
}

/** Stripe's card form in JoyRide's look: navy, Poppins, square corners. */
export const stripeAppearance: Appearance = {
  theme: 'stripe',
  variables: {
    colorPrimary: '#16243f',
    colorText: '#16243f',
    colorDanger: '#b91c1c',
    fontFamily: 'Poppins, system-ui, sans-serif',
    borderRadius: '0px',
  },
}

/** Poppins inside Stripe's form (it runs in Stripe's own frame, so it loads the font itself). */
export const stripeFonts = [{ cssSrc: 'https://fonts.googleapis.com/css2?family=Poppins:wght@400;500;600&display=swap' }]
