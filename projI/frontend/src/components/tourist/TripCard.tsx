import type { TripSearchResult, VehicleType } from '../../types/trip'
import { formatDay, formatDuration, formatPrice, formatTime, vehicleLabel } from '../../utils/tripFormat'
import { ClockIcon, SeatIcon, VehicleTypeIcon } from './icons'

/** From this many seats left (or fewer), the card warns that the trip is almost full. */
const FEW_SEATS = 3

/** Placeholder colours per vehicle type, all from the logo, until trips have their own photos. */
const PLACEHOLDER_COLOURS: Record<string, string> = {
  MOLICEIRO: 'bg-brand-navy text-white',
  TUKTUK: 'bg-brand-orange text-brand-navy',
  KART: 'bg-brand-yellow text-brand-navy',
  TOURIST_TRAIN: 'bg-[#2c3f66] text-white',
}

/** Placeholder colour of a vehicle type without its own colour yet. */
const DEFAULT_PLACEHOLDER_COLOUR = 'bg-brand-navy text-white'

/**
 * A trip of the search results (AC1): departure point, title, start, duration, vehicle, company, seats left and
 * price. A full trip is still shown, dimmed and marked as full, but cannot be selected (AC3).
 */
export function TripCard({ trip }: { trip: TripSearchResult }) {
  const fewSeats = !trip.full && trip.seatsLeft <= FEW_SEATS

  return (
    <article
      aria-disabled={trip.full || undefined}
      className={`group flex w-full flex-col border border-gray-200 bg-white transition-shadow ${
        trip.full ? 'opacity-60 grayscale' : 'hover:shadow-lg'
      }`}
    >
      {/* overflow-hidden keeps the zoomed image inside its frame */}
      <div className="relative overflow-hidden">
        <TripImagePlaceholder vehicleType={trip.vehicleType} zoomOnHover={!trip.full} />
        {trip.full && <Badge className="bg-gray-800 text-white">Full</Badge>}
        {fewSeats && (
          <Badge className="bg-brand-orange text-brand-navy">
            Only {trip.seatsLeft} {trip.seatsLeft === 1 ? 'seat' : 'seats'} left
          </Badge>
        )}
      </div>

      <div className="flex flex-1 flex-col p-5">
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">{trip.departurePoint}</p>
        <h3 className="mt-1 text-lg leading-snug font-semibold text-brand-navy">{trip.title}</h3>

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
          <p className={`flex items-center gap-1.5 text-sm ${fewSeats ? 'font-medium text-brand-orange' : 'text-gray-600'}`}>
            <SeatIcon />
            {trip.full ? 'No seats left' : `${trip.seatsLeft} ${trip.seatsLeft === 1 ? 'seat' : 'seats'} left`}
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

/** Stand-in for the trip's photo: a coloured block with the logo's slanted stripes and the vehicle type. */
/** zoomOnHover: zooms in a little while the card is hovered (not for full trips, which cannot be selected). */
function TripImagePlaceholder({ vehicleType, zoomOnHover }: { vehicleType: VehicleType; zoomOnHover: boolean }) {
  return (
    <div
      role="img"
      aria-label={`${vehicleLabel(vehicleType)} trip`}
      className={`relative aspect-[4/3] overflow-hidden ${PLACEHOLDER_COLOURS[vehicleType] ?? DEFAULT_PLACEHOLDER_COLOUR} ${
        zoomOnHover ? 'transition-transform duration-500 ease-out group-hover:scale-105 motion-reduce:transition-none' : ''
      }`}
    >
      <div aria-hidden="true" className="absolute inset-y-0 right-6 flex gap-3">
        <span className="h-full w-6 -skew-x-[20deg] bg-white/20" />
        <span className="h-full w-10 -skew-x-[20deg] bg-white/30" />
        <span className="h-full w-3 -skew-x-[20deg] bg-white/20" />
      </div>
      <div className="absolute bottom-4 left-4 flex items-center gap-2">
        <VehicleTypeIcon type={vehicleType} className="h-7 w-7" />
        <span className="text-sm font-semibold tracking-wide uppercase">{vehicleLabel(vehicleType)}</span>
      </div>
    </div>
  )
}
