import { Link } from '@tanstack/react-router'
import type { TripSearchResult } from '../../types/trip'
import { formatDay, formatDuration, formatPrice, formatTime, seatsLabel, vehicleLabel } from '../../utils/tripFormat'
import { ClockIcon, SeatIcon, VehicleTypeIcon } from '../shared/icons'
import { TripImage } from './TripImage'

/** The title's link (or button) covers the whole card (::after), so the card is clickable but read as one control. */
const WHOLE_CARD =
  'after:absolute after:inset-0 focus-visible:outline-none focus-visible:after:outline-2 focus-visible:after:outline-offset-2 focus-visible:after:outline-brand-navy'

/** From this many seats left (or fewer), the card warns that the trip is almost full. */
const FEW_SEATS = 3

/**
 * A trip of the search results (AC1): departure point, title, start, duration, vehicle, company, seats left and
 * price. Clicking it opens the trip's page to book it (SCRUM-59). A full trip is still shown, dimmed and marked as
 * full, but cannot be selected (AC3). While the tourist picks a trip for their itinerary (SCRUM-60), clicking it calls
 * `onPick` instead.
 */
export function TripCard({ trip, onPick }: { trip: TripSearchResult; onPick?: () => void }) {
  const fewSeats = !trip.full && trip.seatsLeft <= FEW_SEATS

  return (
    <article
      aria-disabled={trip.full || undefined}
      className={`group relative flex w-full flex-col border border-gray-200 bg-white transition-shadow ${
        trip.full ? 'opacity-60 grayscale' : 'hover:shadow-lg'
      }`}
    >
      {/* overflow-hidden keeps the zoomed image inside its frame */}
      <div className="relative overflow-hidden">
        <TripImage vehicleType={trip.vehicleType} zoomOnHover={!trip.full} />
        {trip.full && <Badge className="bg-gray-800 text-white">Full</Badge>}
        {fewSeats && (
          <Badge className="bg-brand-orange text-brand-navy">
            Only {seatsLabel(trip.seatsLeft)} left
          </Badge>
        )}
      </div>

      <div className="flex flex-1 flex-col p-5">
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">{trip.departurePoint}</p>
        <h3 className="mt-1 text-lg leading-snug font-semibold text-brand-navy">
          {trip.full && trip.title}
          {!trip.full && onPick && (
            <button type="button" onClick={onPick} className={`text-left ${WHOLE_CARD}`}>
              {trip.title}
            </button>
          )}
          {!trip.full && !onPick && (
            <Link
              to="/tourist/trips/$tripId"
              params={{ tripId: trip.id }}
              className={WHOLE_CARD}
            >
              {trip.title}
            </Link>
          )}
        </h3>

        <p className="mt-2 text-sm text-gray-600">
          <time dateTime={trip.startTime}>
            {formatDay(trip.startTime)} · {formatTime(trip.startTime)}
          </time>
        </p>

        <ul className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-sm text-gray-600">
          <li className="flex items-center gap-1.5">
            <ClockIcon />
            {formatDuration(trip.durationMinutes)}
          </li>
          <li className="flex items-center gap-1.5">
            <VehicleTypeIcon type={trip.vehicleType} className="h-4 w-4" />
            {vehicleLabel(trip.vehicleType)}
          </li>
        </ul>
        <p className="mt-1 text-sm text-gray-500">by {trip.companyName}</p>

        <div className="mt-auto flex items-end justify-between gap-3 border-t border-gray-100 pt-4">
          <p className={`flex items-center gap-1.5 text-sm ${fewSeats ? 'font-medium text-brand-orange-dark' : 'text-gray-600'}`}>
            <SeatIcon />
            {trip.full ? 'No seats left' : `${seatsLabel(trip.seatsLeft)} left`}
          </p>
          <p className="text-right text-sm text-gray-500">
            <span className="text-xl font-bold text-brand-navy">{formatPrice(trip.price)}</span> / person
          </p>
        </div>
      </div>
    </article>
  )
}

function Badge({ className, children }: { className: string; children: React.ReactNode }) {
  return (
    <span className={`absolute top-3 left-3 px-2.5 py-1 text-xs font-semibold ${className}`}>{children}</span>
  )
}
