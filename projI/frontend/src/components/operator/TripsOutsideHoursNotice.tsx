import { Link } from '@tanstack/react-router'
import type { TripOutsideHours } from '../../types/operator'
import { formatDay, formatTime } from '../../utils/tripFormat'

/**
 * SCRUM-70 AC13: after a hub's opening hours change, its scheduled trips now outside them. They stay scheduled, with
 * their bookings: the operator decides whether to change or cancel each one.
 */
export function TripsOutsideHoursNotice({ trips, onDismiss }: { trips: TripOutsideHours[]; onDismiss: () => void }) {
  return (
    <div role="alert" className="mt-6 border border-brand-yellow bg-brand-yellow/15 px-5 py-4 text-sm text-brand-navy">
      <div className="flex items-start justify-between gap-4">
        <p className="font-semibold">
          {trips.length === 1 ? '1 scheduled trip is' : `${trips.length} scheduled trips are`} outside the new opening
          hours. They stay scheduled: change or cancel them if needed.
        </p>
        <button type="button" onClick={onDismiss} className="shrink-0 font-medium underline">
          Dismiss
        </button>
      </div>
      <ul className="mt-2 space-y-1">
        {trips.map((trip) => (
          <li key={trip.id}>
            <Link to="/operator/trips/$tripId" params={{ tripId: trip.id }} className="font-medium underline">
              {trip.title}
            </Link>{' '}
            <span className="text-gray-700">
              {formatDay(trip.scheduledStart)}, {formatTime(trip.scheduledStart)}–{formatTime(trip.scheduledEnd)}
            </span>
          </li>
        ))}
      </ul>
    </div>
  )
}
