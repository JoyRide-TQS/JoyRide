import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { useEffect, useState } from 'react'
import { useNow } from '../../../hooks/useNow'
import { cartKeys, getPayment, paymentKeys } from '../../../services/cart'
import type { PaymentDetails } from '../../../types/payment'
import { formatDay, formatPrice, formatTime } from '../../../utils/tripFormat'
import { CheckIcon } from '../../shared/icons'

/** How often to ask whether Stripe's report has arrived, and for how long before saying it is taking a while. */
const POLL_MS = 1_500
const GIVE_UP_MS = 30_000

/**
 * After the card was accepted: the bookings are confirmed only when Stripe's report reaches JoyRide (BR24), usually
 * within seconds. Until then the page asks for the payment's state, then shows the booking codes. A payment that
 * arrived after the seats were released is refunded (BR15), and says so.
 */
export function PaymentResult({ paymentId, failed }: { paymentId: string; failed: boolean }) {
  const queryClient = useQueryClient()
  const [startedAt] = useState(() => Date.now())
  const now = useNow(1_000)
  const timedOut = now - startedAt >= GIVE_UP_MS
  const payment = useQuery({
    queryKey: paymentKeys.details(paymentId),
    queryFn: ({ signal }) => getPayment(paymentId, signal),
    enabled: !failed,
    refetchInterval: (query) => (isWaiting(query.state.data) && Date.now() - startedAt < GIVE_UP_MS ? POLL_MS : false),
  })
  const status = payment.data?.status

  // Paid bookings leave the cart
  useEffect(() => {
    if (status === 'SUCCEEDED' || status === 'REFUNDED') {
      void queryClient.invalidateQueries({ queryKey: cartKeys.all })
    }
  }, [status, queryClient])

  if (failed) {
    return (
      <Outcome tone="error" title="Payment not completed">
        The payment was not completed and nothing was charged. Go back to your cart to try again while your seats are
        held.
        <Actions primary={{ to: '/tourist/cart', label: 'Back to cart' }} />
      </Outcome>
    )
  }
  if (status === 'SUCCEEDED' && payment.data) {
    return <Confirmed payment={payment.data} />
  }
  if (status === 'REFUNDED') {
    return (
      <Outcome tone="error" title="Payment refunded">
        Your payment arrived after the 15 minutes to pay, when your seats had already been released. It has been
        refunded in full. Book again to get new seats.
        <Actions primary={{ to: '/tourist', label: 'Find trips' }} />
      </Outcome>
    )
  }
  if (timedOut) {
    return (
      <Outcome tone="info" title="Still confirming your payment">
        Stripe has not confirmed your payment yet. Your bookings are confirmed as soon as it does, and you will not be
        charged twice. You can leave this page.
        <Actions primary={{ to: '/tourist', label: 'Back to trips' }} />
      </Outcome>
    )
  }
  return (
    <div role="status" className="flex items-center gap-3 py-6 text-brand-navy">
      <span aria-hidden className="h-5 w-5 rounded-full border-2 border-brand-navy/20 border-t-brand-navy motion-safe:animate-spin" />
      Confirming your payment…
    </div>
  )
}

/** Stripe's report has not arrived yet; a declined try (FAILED) can still be followed by a successful one. */
function isWaiting(payment: PaymentDetails | undefined): boolean {
  return payment === undefined || payment.status === 'PENDING' || payment.status === 'FAILED'
}

function Confirmed({ payment }: { payment: PaymentDetails }) {
  return (
    <div role="status">
      <p className="flex items-center gap-2 text-lg font-semibold text-brand-navy">
        <CheckIcon className="h-6 w-6 text-green-600" />
        Payment confirmed
      </p>
      <p className="mt-2 text-gray-700">
        You paid <span className="font-semibold">{formatPrice(payment.amount)}</span>. Show these codes when you board.
      </p>
      <ul className="mt-5 divide-y divide-gray-100 border border-gray-200">
        {payment.bookings.map((booking) => (
          <li key={booking.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 px-4 py-3">
            <div>
              <p className="font-medium text-brand-navy">{booking.tripTitle}</p>
              <p className="text-sm text-gray-600">
                {formatDay(booking.startTime)} · {formatTime(booking.startTime)}
              </p>
            </div>
            <p className="font-mono text-base font-semibold tracking-wider text-brand-navy">{booking.code}</p>
          </li>
        ))}
      </ul>
      <Actions primary={{ to: '/tourist', label: 'Find more trips' }} />
    </div>
  )
}

function Outcome({ tone, title, children }: { tone: 'error' | 'info'; title: string; children: React.ReactNode }) {
  const colours = tone === 'error' ? 'border-red-600 bg-red-50' : 'border-brand-orange bg-brand-yellow/15'
  return (
    <div role={tone === 'error' ? 'alert' : 'status'} className={`border-l-4 px-5 py-4 text-gray-800 ${colours}`}>
      <p className="font-semibold text-brand-navy">{title}</p>
      <div className="mt-1 text-sm">{children}</div>
    </div>
  )
}

function Actions({ primary }: { primary: { to: '/tourist' | '/tourist/cart'; label: string } }) {
  return (
    <Link
      to={primary.to}
      className="clip-corners mt-5 inline-block bg-brand-navy px-5 py-2.5 font-medium text-white hover:bg-brand-navy/85"
    >
      {primary.label}
    </Link>
  )
}
