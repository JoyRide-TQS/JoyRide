import { Link } from '@tanstack/react-router'
import type { ItineraryTrip } from '../../../types/itinerary'
import { codeLabel, formatDay, formatPrice, formatTime, isoDay, vehicleLabel } from '../../../utils/tripFormat'
import { CloseIcon, CompanyIcon, VehicleTypeIcon } from '../../shared/icons'
import { TripImage } from '../TripImage'

interface ItineraryTripCardProps {
  trip: ItineraryTrip
  onRemove: () => void
  removing: boolean
}

/**
 * A trip of the itinerary: its image on the left, its details on the right and × to remove it. A trip that is no longer
 * available (AC10) says why and offers to substitute it (the search, on that day) or remove it.
 */
export function ItineraryTripCard({ trip, onRemove, removing }: ItineraryTripCardProps) {
  const reason = trip.unavailableReason

  return (
    <article
      className={`relative flex flex-col border bg-white sm:flex-row ${reason ? 'border-red-300' : 'border-gray-200'}`}
    >
      <div className={`sm:w-56 sm:shrink-0 lg:w-64 ${reason ? 'opacity-60 grayscale' : ''}`}>
        <TripImage vehicleType={trip.vehicleType} />
      </div>

      <div className="flex flex-1 flex-col p-5 pr-14">
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">{trip.departurePoint}</p>
        <h3 className="mt-1 text-lg leading-snug font-semibold text-brand-navy">
          <Link to="/tourist/trips/$tripId" params={{ tripId: trip.tripId }} className="hover:text-brand-orange-dark">
            {trip.title}
          </Link>
        </h3>
        <p className="mt-2 text-sm text-gray-600">
          <time dateTime={trip.startTime}>{formatDay(trip.startTime)}</time> · {formatTime(trip.startTime)}–
          {formatTime(trip.endTime)}
        </p>
        <ul className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-sm text-gray-600">
          <li className="flex items-center gap-1.5">
            <VehicleTypeIcon type={trip.vehicleType} className="h-4 w-4" />
            {vehicleLabel(trip.vehicleType)}
          </li>
          <li className="flex items-center gap-1.5">
            <CompanyIcon className="h-4 w-4" />
            {trip.companyName}
          </li>
        </ul>
        <p className="mt-auto pt-3 text-sm text-gray-500">
          <span className="text-lg font-bold text-brand-navy">{formatPrice(trip.price)}</span> / person
        </p>

        {reason && (
          <div role="alert" className="mt-4 border-l-4 border-red-500 bg-red-50 px-4 py-3">
            <p className="text-sm font-semibold text-red-800">
              {codeLabel(trip.availability)}: {reason}
            </p>
            <div className="mt-2 flex flex-wrap gap-3">
              <Link
                to="/tourist"
                search={{ date: isoDay(trip.startTime), replace: trip.tripId }}
                className="clip-corners bg-brand-navy px-4 py-1.5 text-sm font-medium text-white hover:bg-brand-navy/85"
              >
                Substitute
              </Link>
              <button
                type="button"
                onClick={onRemove}
                disabled={removing}
                className="clip-corners border border-gray-300 bg-white px-4 py-1.5 text-sm font-medium text-brand-navy hover:bg-gray-50"
              >
                Remove
              </button>
            </div>
          </div>
        )}
      </div>

      <button
        type="button"
        onClick={onRemove}
        disabled={removing}
        aria-label={`Remove ${trip.title} from the itinerary`}
        className="absolute top-3 right-3 flex h-9 w-9 items-center justify-center text-gray-500 hover:bg-gray-100 hover:text-brand-navy disabled:opacity-40"
      >
        <CloseIcon className="h-5 w-5" />
      </button>
    </article>
  )
}
