import { Link } from '@tanstack/react-router'
import type { CompanyTrip } from '../../../types/operator'
import { scheduleText } from '../../../utils/companyTrip'
import { CalendarIcon } from '../../shared/icons'
import { wholeCardLink } from '../../shared/ui'
import { RoutePreview } from '../../shared/map/RoutePreview'
import { StateTag, VisibilityTag } from './TripParts'

/**
 * One trip of the company (SCRUM-54), at a glance: a map of its course, when it runs, its state, whether tourists
 * see it yet (AC9), and its vehicle and driver (SCRUM-56). The whole card opens the trip's page, with everything else.
 */
export function TripCard({ trip }: { trip: CompanyTrip }) {
  const course = trip.route.map((stop) => stop.name).join(' → ')
  return (
    <article className="relative flex w-full flex-col overflow-hidden border border-gray-200 bg-white transition-shadow hover:shadow-lg">
      <RoutePreview stops={trip.route} label={course ? `Map of the route: ${course}` : 'No route'} />

      <div className="flex flex-1 flex-col p-5">
        <div className="flex flex-wrap items-center gap-2">
          <StateTag state={trip.state} />
          <VisibilityTag trip={trip} />
        </div>
        <h2 className="mt-3 text-lg leading-snug font-semibold text-brand-navy">
          <Link to="/operator/trips/$tripId" params={{ tripId: trip.id }} className={wholeCardLink}>
            {trip.title}
          </Link>
        </h2>
        <p className="mt-auto flex items-center gap-2 pt-3 text-sm text-gray-600">
          <CalendarIcon className="h-4 w-4 shrink-0" />
          <span>{scheduleText(trip)}</span>
        </p>
        <p className="mt-1 text-sm text-gray-600">
          <span className="sr-only">Vehicle: </span>
          {trip.vehicleCode ?? <span className="text-gray-400">No vehicle</span>}
          <span aria-hidden="true"> · </span>
          <span className="sr-only">Driver: </span>
          {trip.driverName ?? <span className="text-gray-400">No driver</span>}
        </p>
      </div>
    </article>
  )
}
