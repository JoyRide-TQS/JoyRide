import type { BookingDetails } from '../../../types/booking'
import type { CartItem } from '../../../utils/cart'
import { formatDay, formatPrice, formatTime, seatsLabel, vehicleLabel } from '../../../utils/tripFormat'
import { CalendarIcon, SeatIcon, VehicleTypeIcon } from '../icons'
import { PayBy } from './PayBy'

/** An item of the cart: a single trip, or an itinerary shown as one item with its trips inside. */
export function CartItemCard({ item, now }: { item: CartItem; now: number }) {
  return item.kind === 'trip' ? (
    <SingleTrip booking={item.booking} now={now} />
  ) : (
    <ItineraryItem item={item} now={now} />
  )
}

function SingleTrip({ booking, now }: { booking: BookingDetails; now: number }) {
  const { trip } = booking
  return (
    <article className="flex gap-4 border border-gray-200 bg-white p-5">
      <VehicleBadge type={trip.vehicleType} />
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
          <h3 className="font-semibold text-brand-navy">{trip.title}</h3>
          <p className="text-lg font-bold text-brand-navy">{formatPrice(booking.price)}</p>
        </div>
        <p className="text-sm text-gray-600">
          {trip.companyName} · {trip.departurePoint}
        </p>
        <p className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-gray-700">
          <span className="flex items-center gap-1.5">
            <CalendarIcon className="h-4 w-4" />
            {formatDay(trip.startTime)} · {formatTime(trip.startTime)}–{formatTime(trip.endTime)}
          </span>
          <span className="flex items-center gap-1.5">
            <SeatIcon />
            {seatsLabel(booking.seats)} × {formatPrice(trip.price)}
          </span>
        </p>
        <div className="mt-3">
          <PayBy expiresAt={booking.expiresAt} now={now} />
        </div>
      </div>
    </article>
  )
}

/** One item for the whole itinerary: paid in one step, but each trip keeps its own company and price (BR25). */
function ItineraryItem({ item, now }: { item: Extract<CartItem, { kind: 'itinerary' }>; now: number }) {
  const tripCount = item.bookings.length
  return (
    <article className="border border-gray-200 bg-white p-5">
      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
        <div>
          <p className="text-xs font-semibold tracking-widest text-brand-orange uppercase">Itinerary</p>
          <h3 className="mt-0.5 font-semibold text-brand-navy">
            {tripCount} {tripCount === 1 ? 'trip' : 'trips'} · {seatsLabel(item.seats)}
          </h3>
        </div>
        <p className="text-lg font-bold text-brand-navy">{formatPrice(item.price)}</p>
      </div>
      <ol className="mt-4 divide-y divide-gray-100 border-l-2 border-brand-yellow pl-4">
        {item.bookings.map((booking) => (
          <li key={booking.id} className="flex items-start justify-between gap-4 py-2.5">
            <div className="min-w-0">
              <p className="text-xs text-gray-500">
                {formatDay(booking.trip.startTime)} · {formatTime(booking.trip.startTime)}–
                {formatTime(booking.trip.endTime)}
              </p>
              <p className="font-medium text-brand-navy">{booking.trip.title}</p>
              <p className="text-sm text-gray-600">
                {booking.trip.companyName} · {vehicleLabel(booking.trip.vehicleType)}
              </p>
            </div>
            <p className="shrink-0 text-sm font-semibold text-gray-800">{formatPrice(booking.price)}</p>
          </li>
        ))}
      </ol>
      <div className="mt-3">
        <PayBy expiresAt={item.expiresAt} now={now} />
      </div>
    </article>
  )
}

function VehicleBadge({ type }: { type: string }) {
  return (
    <span
      className="flex h-12 w-12 shrink-0 items-center justify-center bg-brand-yellow/25 text-brand-navy"
      title={vehicleLabel(type)}
    >
      <VehicleTypeIcon type={type} className="h-6 w-6" />
    </span>
  )
}
