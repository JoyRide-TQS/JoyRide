import type { DashboardBooking } from '../../../types/dashboard'
import type { BookingItem } from '../../../utils/dashboard'
import { methodLabel } from '../../../utils/dashboard'
import { formatDay, formatPrice, formatTime, seatsLabel, vehicleLabel } from '../../../utils/tripFormat'
import { CalendarIcon, SeatIcon } from '../icons'
import { TripImage } from '../TripImage'
import type { DashboardCancellation } from './useDashboardCancel'

interface BookingItemCardProps {
  item: BookingItem
  /** "Cancel" was clicked: asks to cancel this (SCRUM-68 AC4) */
  onCancel: (cancellation: DashboardCancellation) => void
  /** A cancellation is on its way: the buttons are disabled */
  cancelling: boolean
}

/**
 * A paid booking on the dashboard, with its trip's image: a single trip, or an itinerary with its trips inside (paid together, BR25). Each
 * shows how it was paid, and the trips still ahead can be cancelled (the backend says which: `cancellable`).
 */
export function BookingItemCard({ item, onCancel, cancelling }: BookingItemCardProps) {
  return item.kind === 'trip' ? (
    <SingleTrip
      booking={item.booking}
      onCancel={() => onCancel({ kind: 'trip', booking: item.booking })}
      cancelling={cancelling}
    />
  ) : (
    <ItineraryItem item={item} onCancel={onCancel} cancelling={cancelling} />
  )
}

interface SingleTripProps {
  booking: DashboardBooking
  onCancel: () => void
  cancelling: boolean
}

function SingleTrip({ booking, onCancel, cancelling }: SingleTripProps) {
  const { trip } = booking
  return (
    <article className="flex flex-col border border-gray-200 bg-white sm:flex-row">
      <div className="sm:w-56 sm:shrink-0 lg:w-64">
        <TripImage vehicleType={trip.vehicleType} />
      </div>
      <div className="min-w-0 flex-1 p-5">
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
          <div className="min-w-0">
            <StatusBadge booking={booking} />
            <h3 className="mt-1 font-semibold text-brand-navy">{trip.title}</h3>
          </div>
          <p className="text-lg font-bold text-brand-navy">{formatPrice(booking.price)}</p>
        </div>
        <p className="text-sm text-gray-600">
          {trip.companyName}
          {trip.departurePoint && ` · ${trip.departurePoint}`}
        </p>
        <p className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-gray-700">
          <span className="flex items-center gap-1.5">
            <CalendarIcon className="h-4 w-4" />
            {formatDay(trip.startTime)} · {formatTime(trip.startTime)}–{formatTime(trip.endTime)}
          </span>
          <span className="flex items-center gap-1.5">
            <SeatIcon />
            {seatsLabel(booking.seats)}
          </span>
        </p>
        <div className="mt-3 flex flex-wrap items-end justify-between gap-3 border-t border-gray-100 pt-3">
          <PaymentLine booking={booking} />
          {booking.cancellable && <CancelButton label={`Cancel ${trip.title}`} onClick={onCancel} disabled={cancelling} />}
        </div>
      </div>
    </article>
  )
}

interface ItineraryItemProps {
  item: Extract<BookingItem, { kind: 'itinerary' }>
  onCancel: (cancellation: DashboardCancellation) => void
  cancelling: boolean
}

/** The itinerary's trips together; each trip can be cancelled on its own, or the whole itinerary at once. */
function ItineraryItem({ item, onCancel, cancelling }: ItineraryItemProps) {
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
          <li key={booking.id} className="flex items-start gap-4 py-3">
            <div className="w-20 shrink-0 sm:w-24">
              <TripImage vehicleType={booking.trip.vehicleType} compact />
            </div>
            <div className="min-w-0 flex-1">
              <p className="text-xs text-gray-500">
                {formatDay(booking.trip.startTime)} · {formatTime(booking.trip.startTime)}–
                {formatTime(booking.trip.endTime)}
              </p>
              <p className="font-medium text-brand-navy">{booking.trip.title}</p>
              <p className="text-sm text-gray-600">
                {booking.trip.companyName} · {vehicleLabel(booking.trip.vehicleType)}
              </p>
              {booking.code && <p className="mt-0.5 text-xs text-gray-500">Code {booking.code}</p>}
            </div>
            <div className="flex shrink-0 flex-col items-end gap-1.5">
              <p className="text-sm font-semibold text-gray-800">{formatPrice(booking.price)}</p>
              {booking.cancellable && (
                <CancelButton
                  label={`Cancel ${booking.trip.title}`}
                  text="Cancel trip"
                  onClick={() => onCancel({ kind: 'itinerary-trip', booking, tripsInItinerary: tripCount })}
                  disabled={cancelling}
                />
              )}
            </div>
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

/** Upcoming, under way (started, so it can no longer be cancelled) or completed. */
function StatusBadge({ booking }: { booking: DashboardBooking }) {
  const { label, colours } =
    booking.status === 'COMPLETED'
      ? { label: 'Completed', colours: 'bg-gray-100 text-gray-700' }
      : booking.cancellable
        ? { label: 'Upcoming', colours: 'bg-brand-yellow/30 text-brand-navy' }
        : { label: 'Under way', colours: 'bg-brand-orange/20 text-brand-navy' }
  return <span className={`inline-block px-2 py-0.5 text-xs font-semibold ${colours}`}>{label}</span>
}

/** AC2: how it was paid and the payment's status; the booking code once confirmed. */
function PaymentLine({ booking, together = false }: { booking: DashboardBooking; together?: boolean }) {
  const { payment } = booking
  return (
    <div className="text-sm">
      <p className="text-gray-700">
        <span className="font-medium text-green-700">{paymentStatusLabel(payment.status)}</span>
        {' · '}
        {methodLabel(payment.method)}
        {together ? ' · paid together' : ` · ${formatPrice(payment.amount)}`}
      </p>
      {!together && booking.code && <p className="mt-0.5 text-xs text-gray-500">Code {booking.code}</p>}
    </div>
  )
}

function paymentStatusLabel(status: string): string {
  return status === 'REFUNDED' ? 'Refunded' : 'Paid'
}

interface CancelButtonProps {
  label: string
  text?: string
  onClick: () => void
  disabled: boolean
}

function CancelButton({ label, text = 'Cancel', onClick, disabled }: CancelButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-label={label}
      className="clip-corners border border-gray-300 bg-white px-3 py-1.5 text-sm font-medium text-red-700 hover:border-red-300 hover:bg-red-50 disabled:opacity-50"
    >
      {text}
    </button>
  )
}
