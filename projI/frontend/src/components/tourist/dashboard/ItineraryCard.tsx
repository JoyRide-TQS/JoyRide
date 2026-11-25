import type { DashboardBooking } from '../../../types/dashboard'
import type { BookingItem } from '../../../utils/dashboard'
import { formatDay, formatPrice, formatTime, seatsLabel, vehicleLabel } from '../../../utils/tripFormat'
import { TripImage } from '../TripImage'
import { CancelButton, PaymentLine } from './BookingParts'
import type { DashboardCancellation } from './useDashboardCancel'

interface ItineraryCardProps {
  item: Extract<BookingItem, { kind: 'itinerary' }>
  onCancel: (cancellation: DashboardCancellation) => void
  cancelling: boolean
}

/**
 * An itinerary's paid trips together (one payment, BR25): each trip can be cancelled on its own, and the whole
 * itinerary at once while none of its trips started (the backend says when: `cancellable`).
 */
export function ItineraryCard({ item, onCancel, cancelling }: ItineraryCardProps) {
  const tripCount = item.bookings.length
  const price = item.bookings.reduce((sum, booking) => sum + booking.price, 0)
  const first = item.bookings[0]
  return (
    <article className="border border-gray-200 bg-white p-5">
      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
        <div>
          <p className="text-xs font-semibold tracking-widest text-brand-orange uppercase">Itinerary</p>
          <h3 className="mt-0.5 font-semibold text-brand-navy">
            {tripCount} {tripCount === 1 ? 'trip' : 'trips'} · {seatsLabel(first.seats)}
          </h3>
        </div>
        <p className="text-lg font-bold text-brand-navy">{formatPrice(price)}</p>
      </div>
      <ol className="mt-4 divide-y divide-gray-100 border-l-2 border-brand-yellow pl-4">
        {item.bookings.map((booking) => (
          <li key={booking.id}>
            <ItineraryTrip
              booking={booking}
              onCancel={() => onCancel({ kind: 'itinerary-trip', booking, tripsInItinerary: tripCount })}
              cancelling={cancelling}
            />
          </li>
        ))}
      </ol>
      <div className="mt-3 flex flex-wrap items-end justify-between gap-3 border-t border-gray-100 pt-3">
        <PaymentLine booking={first} together />
        {item.cancellable && (
          <CancelButton
            label="Cancel the whole itinerary"
            text="Cancel itinerary"
            onClick={() => onCancel({ kind: 'itinerary', itineraryId: item.itineraryId, trips: item.bookings })}
            disabled={cancelling}
          />
        )}
      </div>
    </article>
  )
}

interface ItineraryTripProps {
  booking: DashboardBooking
  onCancel: () => void
  cancelling: boolean
}

/** One trip of the itinerary, with a thumbnail of its image, its price and code, and "Cancel trip" while it can be. */
function ItineraryTrip({ booking, onCancel, cancelling }: ItineraryTripProps) {
  const { trip } = booking
  return (
    <div className="flex items-start gap-4 py-3">
      <div className="w-20 shrink-0 sm:w-24">
        <TripImage vehicleType={trip.vehicleType} compact />
      </div>
      <div className="min-w-0 flex-1">
        <p className="text-xs text-gray-500">
          {formatDay(trip.startTime)} · {formatTime(trip.startTime)}–{formatTime(trip.endTime)}
        </p>
        <p className="font-medium text-brand-navy">{trip.title}</p>
        <p className="text-sm text-gray-600">
          {trip.companyName} · {vehicleLabel(trip.vehicleType)}
        </p>
        {booking.code && <p className="mt-0.5 text-xs text-gray-500">Code {booking.code}</p>}
      </div>
      <div className="flex shrink-0 flex-col items-end gap-1.5">
        <p className="text-sm font-semibold text-gray-800">{formatPrice(booking.price)}</p>
        {booking.cancellable && (
          <CancelButton label={`Cancel ${trip.title}`} text="Cancel trip" onClick={onCancel} disabled={cancelling} />
        )}
      </div>
    </div>
  )
}
