import { PaymentElement, useElements, useStripe } from '@stripe/react-stripe-js'
import { type FormEvent, useState } from 'react'
import { isStripeTestMode } from '../../../services/stripe'
import { formatPrice } from '../../../utils/tripFormat'
import { LockIcon } from '../../shared/icons'

/**
 * Stripe's card form and the Pay button (inside <Elements>). The card details go straight to Stripe; JoyRide never
 * sees them. A declined card is shown here and can be tried again; a card that needs an extra step (3-D Secure) opens
 * it in a window, or in another page that comes back to this one.
 */
export function PaymentForm({ paymentId, amount, onPaid }: { paymentId: string; amount: number; onPaid: () => void }) {
  const stripe = useStripe()
  const elements = useElements()
  const [ready, setReady] = useState(false)
  const [paying, setPaying] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function pay(event: FormEvent) {
    event.preventDefault()
    if (!stripe || !elements) {
      return
    }
    setPaying(true)
    setError(null)
    const result = await stripe.confirmPayment({
      elements,
      redirect: 'if_required',
      confirmParams: { return_url: `${window.location.origin}/tourist/checkout/${encodeURIComponent(paymentId)}` },
    })
    if (result.error) {
      setError(result.error.message ?? 'The payment could not be completed. Try again or use another card.')
      setPaying(false)
      return
    }
    onPaid()
  }

  return (
    <form onSubmit={(event) => void pay(event)} aria-label="Card payment">
      {isStripeTestMode && (
        <p className="mb-5 border-l-4 border-brand-orange bg-brand-yellow/15 px-4 py-3 text-sm text-gray-800">
          Test mode: no money moves. Pay with the card 4242 4242 4242 4242, any future date and any CVC
          (4000 0000 0000 0002 is declined).
        </p>
      )}
      <PaymentElement onReady={() => setReady(true)} options={{ layout: 'tabs' }} />
      {error && (
        <p role="alert" className="mt-4 border-l-4 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-800">
          {error}
        </p>
      )}
      <button
        type="submit"
        disabled={!stripe || !ready || paying}
        className="clip-corners mt-6 flex w-full items-center justify-center gap-2 bg-brand-navy px-5 py-3.5 text-lg font-semibold text-white hover:bg-brand-navy/85 disabled:cursor-not-allowed disabled:opacity-50"
      >
        <LockIcon className="h-5 w-5" />
        {paying ? 'Paying…' : `Pay ${formatPrice(amount)}`}
      </button>
    </form>
  )
}
