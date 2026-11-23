import type { CompanyTrip, RouteStop, TripState } from '../../../types/operator'
import { visibilityReason } from '../../../utils/companyTrip'
import { codeLabel } from '../../../utils/tripFormat'
import { EyeIcon, EyeOffIcon } from '../../tourist/icons'

const STATE_BADGES: Record<TripState, string> = {
  SCHEDULED: 'bg-brand-navy/10 text-brand-navy',
  IN_PROGRESS: 'bg-brand-yellow/30 text-brand-navy',
  COMPLETED: 'bg-emerald-100 text-emerald-800',
  CANCELLED: 'bg-gray-100 text-gray-500',
}

/** Longer routes show their first and last stops, and how many are in between. */
const MAX_STOPS_SHOWN = 4

/** The trip's state as a tag: Scheduled, In progress, Completed or Cancelled. */
export function StateTag({ state }: { state: TripState }) {
  return <span className={`px-2.5 py-1 text-xs font-semibold ${STATE_BADGES[state]}`}>{codeLabel(state)}</span>
}

/**
 * Whether tourists see the trip, as a small tag with an eye: "Visible", or "Hidden" with what it still needs on hover
 * (and for screen readers).
 */
export function VisibilityTag({ trip }: { trip: CompanyTrip }) {
  const text = trip.visibleToTourists ? 'Visible to tourists' : `Hidden from tourists: ${visibilityReason(trip)}`
  return (
    <span
      title={text}
      className={`inline-flex items-center gap-1 px-2 py-1 text-xs font-semibold ${
        trip.visibleToTourists ? 'bg-emerald-100 text-emerald-800' : 'bg-gray-100 text-gray-500'
      }`}
    >
      {trip.visibleToTourists ? <EyeIcon className="h-3.5 w-3.5" /> : <EyeOffIcon className="h-3.5 w-3.5" />}
      <span aria-hidden="true">{trip.visibleToTourists ? 'Visible' : 'Hidden'}</span>
      <span className="sr-only">{text}</span>
    </span>
  )
}

interface CourseListProps {
  stops: RouteStop[]
  /** Every stop, instead of the first, "N more stops" and the last */
  showAll?: boolean
  /** Each stop's coordinates under its name */
  showCoordinates?: boolean
}

/** The stops in order on a vertical line: departure and arrival in orange, the stops between in navy. */
export function CourseList({ stops, showAll = false, showCoordinates = false }: CourseListProps) {
  if (stops.length === 0) return <p className="my-4 text-sm text-gray-400">No route</p>
  const shown: (RouteStop | number)[] =
    showAll || stops.length <= MAX_STOPS_SHOWN ? stops : [stops[0], stops.length - 2, stops[stops.length - 1]]
  return (
    <ol aria-label="Course" className="my-4">
      {shown.map((item, index) => {
        const last = index === shown.length - 1
        const end = index === 0 || last
        const dot =
          typeof item === 'number' ? 'border-2 border-gray-300 bg-white' : end ? 'bg-brand-orange' : 'bg-brand-navy'
        return (
          <li key={index} className="relative flex items-start gap-3 pb-3 last:pb-0">
            {!last && <span aria-hidden="true" className="absolute top-3 left-[5px] h-full w-0.5 bg-gray-200" />}
            <span aria-hidden="true" className={`relative mt-1 h-3 w-3 shrink-0 rounded-full ${dot}`} />
            {typeof item === 'number' ? (
              <span className="text-sm text-gray-400 italic">
                {item} more {item === 1 ? 'stop' : 'stops'}
              </span>
            ) : (
              <span>
                <span className={`block text-sm ${end ? 'font-medium text-gray-800' : 'text-gray-600'}`}>
                  {item.name}
                  {showAll && end && (
                    <span className="ml-2 text-xs font-normal text-gray-500">
                      {index === 0 ? 'Departure' : 'Arrival'}
                    </span>
                  )}
                </span>
                {showCoordinates && (
                  <span className="block text-xs text-gray-400">
                    {item.latitude.toFixed(5)}, {item.longitude.toFixed(5)}
                  </span>
                )}
              </span>
            )}
          </li>
        )
      })}
    </ol>
  )
}
