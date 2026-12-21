import { Link } from '@tanstack/react-router'
import { apiErrorMessage } from '../../../services/ApiError'
import type { TripDetails } from '../../../types/trip'
import { bookingCutoffLabel, paymentHoldLabel, totalPrice } from '../../../utils/booking'
import { formatLongDay, formatPrice, formatTime } from '../../../utils/tripFormat'
import { CalendarIcon, CheckIcon } from '../../shared/icons'
import { BookButton } from './BookButton'
import { SeatPicker } from './SeatPicker'
import { FormError } from '../../shared/FormParts'

interface BookingPanelProps {
  trip: TripDetails
  seats: number
  maxSeats: number
  onSeatsChange: (seats: number) => void
  onNotice: (message: string) => void
  canBook: boolean
  booking: boolean
  error: Error | null
  onBook: () => void
}

/** Price, date, seats, total and the button to book; on small screens the button is in MobileBookingBar instead. */
export function BookingPanel({
  trip,
  seats,
  maxSeats,
  onSeatsChange,
  onNotice,
  canBook,
  booking,
  error,
  onBook,
}: BookingPanelProps) {
  // Each company sets its own (SCRUM-70)
  const cutoff = bookingCutoffLabel(trip.bookingCutoffMinutes)
  const hold = paymentHoldLabel(trip.paymentHoldMinutes)
  return (
    <div className="border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
      <p className="text-gray-600">
        <span className="text-3xl font-bold text-brand-navy">{formatPrice(trip.price)}</span> per person
      </p>

      <div className="mt-6">
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">Date</p>
        <div className="mt-2 flex items-center gap-3 border border-gray-300 bg-gray-50 px-4 py-3 text-brand-navy">
          <CalendarIcon />
          <span>
            <time dateTime={trip.startTime}>{formatLongDay(trip.startTime)}</time> · {formatTime(trip.startTime)}
          </span>
        </div>
        <Link
          to="/tourist"
          search={{ departurePoint: trip.departurePoint, vehicleType: trip.vehicleType }}
          className="mt-2 inline-block text-sm font-medium text-brand-navy underline underline-offset-4 hover:text-brand-orange-dark"
        >
          Other dates
        </Link>
      </div>

      {!trip.bookable && <Notice>Bookings for this trip are closed: they close {cutoff}.</Notice>}
      {trip.bookable && maxSeats === 0 && <Notice>This trip is full: there are no seats left.</Notice>}

      {canBook && (
        <>
          <SeatPicker
            trip={trip}
            seats={seats}
            maxSeats={maxSeats}
            onChange={onSeatsChange}
            onLimitReached={onNotice}
            disabled={booking}
          />
          <Total trip={trip} seats={seats} />
          <BookButton
            seats={seats}
            pending={booking}
            onClick={onBook}
            className="mt-6 hidden w-full px-6 py-3.5 text-lg md:block"
          />
        </>
      )}

      <FormError title="Could not book this trip" message={error ? apiErrorMessage(error, error.message) : null} className="mt-4" />

      <ul className="mt-6 space-y-4 border-t border-gray-100 pt-6">
        <Assurance title={`Seats held for ${hold}`}>
          Booking reserves your seats; pay within {hold} to keep them.
        </Assurance>
        <Assurance title="One price per seat">Everyone pays the same: no adult or child rates.</Assurance>
        <Assurance title={trip.bookingCutoffMinutes > 0 ? `Book until ${cutoff}` : 'Book until departure'}>
          After that, bookings for this trip close.
        </Assurance>
      </ul>
    </div>
  )
}

function Total({ trip, seats }: { trip: TripDetails; seats: number }) {
  return (
    <div className="mt-6 flex items-end justify-between border-t border-gray-100 pt-5">
      <div>
        <p className="font-semibold text-brand-navy">Total</p>
        <p className="text-sm text-gray-500">
          {seats} × {formatPrice(trip.price)}
        </p>
      </div>
      <p aria-live="polite" className="text-3xl font-bold text-brand-navy">
        {formatPrice(totalPrice(trip, seats))}
      </p>
    </div>
  )
}

function Assurance({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <li className="flex gap-3">
      <CheckIcon className="mt-0.5 h-5 w-5 shrink-0 text-green-600" />
      <div>
        <p className="text-sm font-semibold text-brand-navy">{title}</p>
        <p className="text-sm text-gray-600">{children}</p>
      </div>
    </li>
  )
}

function Notice({ children }: { children: React.ReactNode }) {
  return <p className="mt-6 border border-gray-300 bg-gray-50 px-4 py-3 text-sm text-gray-700">{children}</p>
}
