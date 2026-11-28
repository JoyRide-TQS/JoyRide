import { formatPrice } from '../../../utils/tripFormat'
import { LockIcon, ShieldIcon } from '../../shared/icons'

/** The total, the Checkout button and what the tourist should know before paying. */
export function OrderSummary({
  itemCount,
  total,
  pending,
  error,
  onCheckout,
}: {
  itemCount: number
  total: number
  pending: boolean
  error: string | null
  onCheckout: () => void
}) {
  return (
    <section aria-labelledby="order-summary" className="border border-gray-200 bg-white p-6 shadow-sm">
      <h2 id="order-summary" className="text-lg font-semibold text-brand-navy">
        Order summary
      </h2>
      <dl className="mt-4 flex items-baseline justify-between gap-4">
        <dt className="text-gray-700">Total</dt>
        <dd className="text-2xl font-bold text-brand-navy">{formatPrice(total)}</dd>
      </dl>

      <button
        type="button"
        onClick={onCheckout}
        disabled={itemCount === 0 || pending}
        className="clip-corners mt-6 w-full bg-brand-navy px-5 py-3.5 text-lg font-semibold text-white hover:bg-brand-navy/85 disabled:cursor-not-allowed disabled:opacity-50"
      >
        {pending ? 'Starting checkout…' : `Checkout (${itemCount})`}
      </button>
      {error && (
        <p role="alert" className="mt-3 border-l-4 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-800">
          {error}
        </p>
      )}

      <p className="mt-5 flex gap-2 text-sm text-gray-700">
        <LockIcon className="h-5 w-5 shrink-0 text-green-700" />
        You will not be charged until you confirm your card on the next page.
      </p>
      <div className="mt-5 border-t border-gray-200 pt-5">
        <p className="flex items-center gap-2 font-semibold text-brand-navy">
          <ShieldIcon className="h-5 w-5 text-green-700" />
          Safe payment
        </p>
        <p className="mt-2 text-sm text-gray-600">
          Card payments are processed by Stripe. JoyRide never sees or stores your card number.
        </p>
      </div>
    </section>
  )
}
