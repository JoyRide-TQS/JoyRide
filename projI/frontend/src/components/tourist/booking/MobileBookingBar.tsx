import type { TripDetails } from '../../../types/trip'
import { totalPrice } from '../../../utils/booking'
import { formatPrice, seatsLabel } from '../../../utils/tripFormat'
import { BookButton } from './BookButton'

/** On small screens the booking panel is below the details, so the total and the button stay at the bottom. */
export function MobileBookingBar({
  trip,
  seats,
  booking,
  onBook,
}: {
  trip: TripDetails
  seats: number
  booking: boolean
  onBook: () => void
}) {
  return (
    <div className="fixed inset-x-0 bottom-0 z-20 flex items-center justify-between gap-4 border-t border-gray-200 bg-white px-6 py-4 shadow-[0_-4px_12px_rgba(0,0,0,0.06)] md:hidden">
      <div>
        <p className="text-xl font-bold text-brand-navy">{formatPrice(totalPrice(trip, seats))}</p>
        <p className="text-sm text-gray-500">{seatsLabel(seats)}</p>
      </div>
      <BookButton seats={seats} pending={booking} onClick={onBook} className="px-6 py-3" />
    </div>
  )
}
