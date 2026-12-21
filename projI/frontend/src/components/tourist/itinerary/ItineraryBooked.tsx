import { Link } from '@tanstack/react-router'
import type { Itinerary } from '../../../types/itinerary'
import { formatPrice, seatsLabel } from '../../../utils/tripFormat'
import { CheckIcon } from '../../shared/icons'
import { largePrimaryButton, largeSecondaryButton } from '../../shared/ui'

/** The itinerary was booked: one unpaid booking per trip, each to be paid within its company's time to pay (BR15). */
export function ItineraryBooked({ itinerary, onStartNew }: { itinerary: Itinerary; onStartNew: () => void }) {
  return (
    <div role="status" className="border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
      <span className="flex items-center gap-2 text-lg font-semibold text-brand-navy">
        <CheckIcon className="h-6 w-6 text-green-600" />
        Itinerary booked
      </span>
      <p className="mt-4 text-gray-700">
        {itinerary.trips.length} {itinerary.trips.length === 1 ? 'trip' : 'trips'} · {seatsLabel(itinerary.seats)} ·{' '}
        <span className="font-semibold">{formatPrice(itinerary.totalPrice)}</span>
      </p>
      <div className="mt-6 border-l-4 border-brand-orange bg-brand-yellow/15 px-4 py-3">
        <p className="font-semibold text-brand-navy">Pay soon to keep your seats</p>
        <p className="mt-1 text-sm text-gray-700">
          Your seats are held on every trip for a limited time, shown in the cart. After it, unpaid bookings expire and
          their seats are released.
        </p>
      </div>
      <div className="mt-6 flex flex-wrap gap-3">
        <Link
          to="/tourist/cart"
          className={largePrimaryButton}
        >
          Go to cart
        </Link>
        <button
          type="button"
          onClick={onStartNew}
          className={largeSecondaryButton}
        >
          Make a new itinerary
        </button>
        <Link
          to="/tourist"
          className={largeSecondaryButton}
        >
          Back to trips
        </Link>
      </div>
    </div>
  )
}
