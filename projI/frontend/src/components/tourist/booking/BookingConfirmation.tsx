import { Link } from '@tanstack/react-router'
import type { Booking } from '../../../types/booking'
import { formatPrice, formatTime, seatsLabel } from '../../../utils/tripFormat'
import { CheckIcon } from '../../shared/icons'

/** The booking was made: what was booked, and until when it must be paid (BR15). */
export function BookingConfirmation({ booking }: { booking: Booking }) {
  return (
    <div role="status" className="border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
      <span className="flex items-center gap-2 text-lg font-semibold text-brand-navy">
        <CheckIcon className="h-6 w-6 text-green-600" />
        Seats reserved
      </span>
      <p className="mt-4 text-gray-700">
        {seatsLabel(booking.seats)} · <span className="font-semibold">{formatPrice(booking.price)}</span>
      </p>
      <div className="mt-6 border-l-4 border-brand-orange bg-brand-yellow/15 px-4 py-3">
        <p className="font-semibold text-brand-navy">
          Pay by <time dateTime={booking.expiresAt}>{formatTime(booking.expiresAt)}</time>
        </p>
        <p className="mt-1 text-sm text-gray-700">
          You have 15 minutes to pay. After that, the booking expires and the seats are released.
        </p>
      </div>
      <div className="mt-6 flex flex-wrap gap-3">
        <Link
          to="/tourist/cart"
          className="clip-corners bg-brand-navy px-5 py-2.5 font-medium text-white hover:bg-brand-navy/85"
        >
          Go to cart
        </Link>
        <Link
          to="/tourist"
          className="clip-corners border border-gray-300 px-5 py-2.5 font-medium text-brand-navy hover:bg-gray-50"
        >
          Back to trips
        </Link>
      </div>
    </div>
  )
}
