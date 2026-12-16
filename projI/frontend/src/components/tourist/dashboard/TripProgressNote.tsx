import type { DashboardBooking } from '../../../types/dashboard'
import { formatTime } from '../../../utils/tripFormat'
import { formatRelative } from '../../../utils/relativeTime'
import { bookingProgress } from '../../../utils/tripProgress'
import { RoutePreview } from '../../shared/map/RoutePreview'
import type { RouteStop } from '../../../types/operator'

/** One array for every render, so the map is not made again each time the dashboard refreshes */
const NO_STOPS: RouteStop[] = []

/**
 * How the booked trip is really going: waiting for a late start, under way since when and, while it is, where its
 * vehicle is on a map (SCRUM-429); or when it really ended. Nothing before the scheduled start.
 */
export function TripProgressNote({ booking, now }: { booking: DashboardBooking; now: Date }) {
  const { progress, trip } = booking
  switch (bookingProgress(booking, now)) {
    case 'startingLate':
      return <p className="mt-2 text-sm text-gray-600">The trip hasn't started yet: the company will start it soon.</p>
    case 'underWay':
      return (
        <div className="mt-3 space-y-2">
          <p className="text-sm text-gray-700">
            {progress.actualStart ? `Under way since ${formatTime(progress.actualStart)}` : 'Under way'}
          </p>
          {progress.vehicle ? (
            <>
              <RoutePreview
                stops={NO_STOPS}
                vehicle={progress.vehicle}
                label={`Where the vehicle of ${trip.title} is now`}
                height="h-40"
              />
              {progress.vehicle.updatedAt && (
                <p className="text-xs text-gray-500">
                  Vehicle position updated {formatRelative(progress.vehicle.updatedAt, now)}
                </p>
              )}
            </>
          ) : (
            <p className="text-xs text-gray-500">The vehicle's position will show here once it reports it.</p>
          )}
        </div>
      )
    case 'completed':
      return progress.actualEnd ? (
        <p className="mt-2 text-sm text-gray-600">Ended at {formatTime(progress.actualEnd)}</p>
      ) : null
    default:
      return null
  }
}
