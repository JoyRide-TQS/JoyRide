import { Elements } from '@stripe/react-stripe-js'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { useState } from 'react'
import { CheckoutSummary } from '../../components/tourist/checkout/CheckoutSummary'
import { PaymentForm } from '../../components/tourist/checkout/PaymentForm'
import { PaymentResult } from '../../components/tourist/checkout/PaymentResult'
import { getPayment, paymentKeys } from '../../services/cart'
import { isFakePayment, stripeAppearance, stripeFonts, stripePromise } from '../../services/stripe'
import type { Payment } from '../../types/payment'
import { largeSecondaryButton } from '../../components/shared/ui'

const route = getRouteApi('/tourist/checkout/$paymentId')

/** Stripe's redirect_status after a payment step on another page: these mean the card was accepted. */
const ACCEPTED = new Set(['succeeded', 'processing'])

/**
 * Paying the payment started by Checkout (SCRUM-62): Stripe's card form on the left, what is paid on the right. Once
 * the card is accepted, the page waits for Stripe's report to confirm the bookings (BR24) and shows their codes.
 * The clientSecret Stripe's form needs lives only in memory: after a reload, Checkout is started again from the cart
 * (it reuses the same payment, so nothing is charged twice).
 */
export function CheckoutPage() {
  const { paymentId } = route.useParams()
  const { redirect_status: redirectStatus } = route.useSearch()
  const [cardAccepted, setCardAccepted] = useState(false)
  const started = useQueryClient().getQueryData<Payment>(paymentKeys.one(paymentId))
  const details = useQuery({
    queryKey: paymentKeys.details(paymentId),
    queryFn: ({ signal }) => getPayment(paymentId, signal),
  })

  function paymentStep() {
    if (redirectStatus !== undefined || cardAccepted) {
      return <PaymentResult paymentId={paymentId} failed={redirectStatus !== undefined && !ACCEPTED.has(redirectStatus)} />
    }
    if (details.data?.status === 'SUCCEEDED') {
      return <PaymentResult paymentId={paymentId} failed={false} />
    }
    if (!started) {
      return (
        <Notice>
          This payment was started earlier. Go back to your cart and check out again: you will not be charged twice.
          <BackToCart />
        </Notice>
      )
    }
    if (isFakePayment(started.clientSecret)) {
      return (
        <Notice>
          The backend uses the fake payment gateway (JOYRIDE_PAYMENTS_GATEWAY=fake), so there is no card form. Set it to
          stripe to pay with a test card.
          <BackToCart />
        </Notice>
      )
    }
    if (!stripePromise) {
      return (
        <Notice>
          Card payments are not set up: the app was built without a Stripe publishable key (STRIPE_PUBLIC_KEY).
          <BackToCart />
        </Notice>
      )
    }
    return (
      <Elements
        stripe={stripePromise}
        options={{ clientSecret: started.clientSecret, appearance: stripeAppearance, fonts: stripeFonts, locale: 'en' }}
      >
        <PaymentForm paymentId={paymentId} amount={started.amount} onPaid={() => setCardAccepted(true)} />
      </Elements>
    )
  }

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <nav aria-label="Breadcrumb" className="text-sm text-gray-500">
        <Link to="/tourist/cart" className="hover:text-brand-orange-dark">
          Cart
        </Link>
        <span aria-hidden className="mx-2">
          ›
        </span>
        <span aria-current="page" className="text-brand-navy">
          Checkout
        </span>
      </nav>
      <h1 className="mt-2 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Checkout</h1>

      <div className="mt-8 grid gap-8 lg:grid-cols-12 lg:items-start lg:gap-10">
        <section aria-labelledby="payment" className="border border-gray-200 bg-white p-6 shadow-sm sm:p-8 lg:col-span-7">
          <h2 id="payment" className="mb-5 text-lg font-semibold text-brand-navy">
            Payment
          </h2>
          {paymentStep()}
        </section>
        <aside className="lg:sticky lg:top-8 lg:col-span-5">
          <CheckoutSummary payment={details.data} />
        </aside>
      </div>
    </div>
  )
}

function Notice({ children }: { children: React.ReactNode }) {
  return (
    <div className="border-l-4 border-brand-orange bg-brand-yellow/15 px-5 py-4 text-sm text-gray-800">{children}</div>
  )
}

function BackToCart() {
  return (
    <Link
      to="/tourist/cart"
      className={`${largeSecondaryButton} mt-4 block w-fit bg-white`}
    >
      Back to cart
    </Link>
  )
}
