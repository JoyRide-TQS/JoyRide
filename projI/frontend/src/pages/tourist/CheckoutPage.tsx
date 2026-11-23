import { useQueryClient } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { paymentKeys } from '../../services/cart'
import type { Payment } from '../../types/payment'
import { formatPrice } from '../../utils/tripFormat'

const route = getRouteApi('/tourist/checkout/$paymentId')

/**
 * Where Checkout leads (SCRUM-62): the payment was started and waits for the card. Stand-in until the card form
 * (Stripe Elements, with the payment's clientSecret) is built; nothing is charged here.
 */
export function CheckoutPage() {
  const { paymentId } = route.useParams()
  const payment = useQueryClient().getQueryData<Payment>(paymentKeys.one(paymentId))

  return (
    <div className="mx-auto max-w-2xl px-6 py-10">
      <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Checkout</h1>
      <div className="mt-8 border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
        {payment ? (
          <dl className="flex items-baseline justify-between gap-4">
            <dt className="text-gray-700">Total to pay</dt>
            <dd className="text-2xl font-bold text-brand-navy">{formatPrice(payment.amount)}</dd>
          </dl>
        ) : (
          <p className="text-gray-700">This payment was started earlier. Go back to your cart to check out again.</p>
        )}
        <p className="mt-6 border-l-4 border-brand-orange bg-brand-yellow/15 px-4 py-3 text-sm text-gray-800">
          The card form is not available yet. Nothing has been charged.
        </p>
        <Link
          to="/tourist/cart"
          className="clip-corners mt-6 inline-block border border-gray-300 px-5 py-2.5 font-medium text-brand-navy hover:bg-gray-50"
        >
          Back to cart
        </Link>
      </div>
    </div>
  )
}
