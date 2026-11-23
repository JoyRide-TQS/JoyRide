import { Link } from '@tanstack/react-router'
import type { CompanyTrip } from '../../../types/operator'
import { scheduleText } from '../../../utils/companyTrip'
import { formatDuration, formatPrice, seatsLabel } from '../../../utils/tripFormat'
import { CalendarIcon, ClockIcon, PinIcon, SeatIcon } from '../../tourist/icons'
import { wholeCardLink } from '../ui'
import { RoutePreview } from './RoutePreview'
import { CourseList, StateTag, VisibilityTag } from './TripParts'

/**
 * One trip of the company (SCRUM-54): a map of its course, the stops in order, when it runs, its seats and price, its
 * state and whether tourists see it yet (AC9). The whole card opens the trip's page.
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
        <p className="mt-1 flex items-center gap-1.5 text-sm text-gray-500">
          <PinIcon className="h-4 w-4 shrink-0" />
          From {trip.hubName}
        </p>

        <CourseList stops={trip.route} />

        <ul className="mt-auto grid grid-cols-2 gap-x-4 gap-y-2 border-t border-gray-100 pt-4 text-sm text-gray-600">
          <li className="col-span-2 flex items-center gap-2">
            <CalendarIcon className="h-4 w-4 shrink-0" />
            <span>{scheduleText(trip)}</span>
          </li>
          <li className="flex items-center gap-2">
            <ClockIcon />
            <span>{formatDuration(trip.durationMinutes)}</span>
          </li>
          <li className="flex items-center gap-2">
            <SeatIcon />
            <span>{seatsLabel(trip.capacity)}</span>
          </li>
          <li className="col-span-2 text-right font-semibold text-brand-navy">
            {formatPrice(trip.pricePerSeat)} <span className="font-normal text-gray-500">per seat</span>
          </li>
        </ul>
      </div>
    </article>
  )
}
