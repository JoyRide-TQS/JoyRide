import type { BookingDetails } from '../../../types/booking'
import type { CartItem } from '../../../utils/cart'
import { formatDay, formatPrice, formatTime, seatsLabel, vehicleLabel } from '../../../utils/tripFormat'
import { CalendarIcon, CloseIcon, SeatIcon, VehicleTypeIcon } from '../../shared/icons'
import { PayBy } from './PayBy'
import type { CartRemoval } from './useCartRemoval'

interface CartItemCardProps {
  item: CartItem
  now: number
  /** × was clicked: asks to take this out of the cart (SCRUM-61) */
  onRemove: (removal: CartRemoval) => void
  /** A removal is on its way: the × are disabled */
  removing: boolean
}

/**
 * An item of the cart: a single trip, or an itinerary shown as one item with its trips inside. Each has × to take it
 * out of the cart (SCRUM-61): the single trip, the whole itinerary, or one trip of the itinerary.
 */
export function CartItemCard({ item, now, onRemove, removing }: CartItemCardProps) {
  return item.kind === 'trip' ? (
    <SingleTrip
      booking={item.booking}
      now={now}
      onRemove={() => onRemove({ kind: 'trip', booking: item.booking })}
      removing={removing}
    />
  ) : (
    <ItineraryItem item={item} now={now} onRemove={onRemove} removing={removing} />
  )
}

interface SingleTripProps {
  booking: BookingDetails
  now: number
  onRemove: () => void
  removing: boolean
}

function SingleTrip({ booking, now, onRemove, removing }: SingleTripProps) {
  const { trip } = booking
  return (
    <article className="relative flex gap-4 border border-gray-200 bg-white p-5 pr-14">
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
      <RemoveButton label={`Remove ${trip.title} from the cart`} onClick={onRemove} disabled={removing} corner />
    </article>
  )
}

interface ItineraryItemProps {
  item: Extract<CartItem, { kind: 'itinerary' }>
  now: number
  onRemove: (removal: CartRemoval) => void
  removing: boolean
}

/**
 * One item for the whole itinerary: paid in one step, but each trip keeps its own company and price (BR25). × on the
 * item removes the whole itinerary; × on a trip removes only that trip, and the others are still paid together.
 */
function ItineraryItem({ item, now, onRemove, removing }: ItineraryItemProps) {
  const tripCount = item.bookings.length
  return (
    <article className="relative border border-gray-200 bg-white p-5 pr-14">
      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
        <div>
          <p className="text-xs font-semibold tracking-widest text-brand-orange-dark uppercase">Itinerary</p>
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
            <div className="flex shrink-0 items-start gap-1">
              <p className="text-sm font-semibold text-gray-800">{formatPrice(booking.price)}</p>
              <RemoveButton
                label={`Remove ${booking.trip.title} from the itinerary`}
                onClick={() => onRemove({ kind: 'itinerary-trip', booking, tripsInItinerary: tripCount })}
                disabled={removing}
              />
            </div>
          </li>
        ))}
      </ol>
      <div className="mt-3">
        <PayBy expiresAt={item.expiresAt} now={now} />
      </div>
      <RemoveButton
        label="Remove the whole itinerary from the cart"
        onClick={() => onRemove({ kind: 'itinerary', itineraryId: item.itineraryId, trips: item.bookings })}
        disabled={removing}
        corner
      />
    </article>
  )
}

interface RemoveButtonProps {
  label: string
  onClick: () => void
  disabled: boolean
  /** In the top right corner of its card, as on the itinerary page; otherwise beside a trip's price */
  corner?: boolean
}

/** × to take something out of the cart, like the one that removes a trip from the itinerary (SCRUM-60). */
function RemoveButton({ label, onClick, disabled, corner = false }: RemoveButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-label={label}
      title={label}
      className={`flex items-center justify-center text-gray-500 hover:bg-gray-100 hover:text-brand-navy disabled:opacity-40 ${
        corner ? 'absolute top-3 right-3 h-9 w-9' : '-mt-1.5 h-8 w-8'
      }`}
    >
      <CloseIcon className={corner ? 'h-5 w-5' : 'h-4 w-4'} />
    </button>
  )
}

function VehicleBadge({ type }: { type: string | null }) {
  return (
    <span
      className="flex h-12 w-12 shrink-0 items-center justify-center bg-brand-yellow/25 text-brand-navy"
      title={vehicleLabel(type)}
    >
      <VehicleTypeIcon type={type} className="h-6 w-6" />
    </span>
  )
}
