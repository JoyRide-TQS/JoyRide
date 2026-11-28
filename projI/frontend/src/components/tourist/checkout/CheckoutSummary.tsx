import type { PaymentDetails } from '../../../types/payment'
import { formatDay, formatPrice, formatTime } from '../../../utils/tripFormat'
import { ShieldIcon } from '../../shared/icons'

/** What is being paid: each booking with its trip and price, and the total. */
export function CheckoutSummary({ payment }: { payment: PaymentDetails | undefined }) {
  return (
    <section aria-labelledby="checkout-summary" className="border border-gray-200 bg-white p-6 shadow-sm">
      <h2 id="checkout-summary" className="text-lg font-semibold text-brand-navy">
        Order summary
      </h2>
      {payment ? (
        <>
          <ul className="mt-4 divide-y divide-gray-100">
            {payment.bookings.map((booking) => (
              <li key={booking.id} className="flex items-start justify-between gap-4 py-2.5">
                <div className="min-w-0">
                  <p className="font-medium text-brand-navy">{booking.tripTitle}</p>
                  <p className="text-sm text-gray-600">
                    {formatDay(booking.startTime)} · {formatTime(booking.startTime)}
                  </p>
                </div>
                <p className="shrink-0 text-sm font-semibold text-gray-800">{formatPrice(booking.price)}</p>
              </li>
            ))}
          </ul>
          <dl className="mt-3 flex items-baseline justify-between gap-4 border-t border-gray-200 pt-4">
            <dt className="text-gray-700">Total</dt>
            <dd className="text-2xl font-bold text-brand-navy">{formatPrice(payment.amount)}</dd>
          </dl>
        </>
      ) : (
        <div aria-label="Loading the order" className="mt-4 space-y-3 motion-safe:animate-pulse">
          <div className="h-10 bg-gray-200" />
          <div className="h-10 bg-gray-200" />
        </div>
      )}
      <p className="mt-5 flex gap-2 border-t border-gray-200 pt-5 text-sm text-gray-600">
        <ShieldIcon className="h-5 w-5 shrink-0 text-green-700" />
        Card payments are processed by Stripe. JoyRide never sees or stores your card number.
      </p>
    </section>
  )
}
