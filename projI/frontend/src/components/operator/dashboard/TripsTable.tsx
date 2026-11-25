import { Link } from '@tanstack/react-router'
import type { DashboardTrip } from '../../../types/operator'
import { formatDay, formatTime } from '../../../utils/tripFormat'
import { StateTag } from '../trips/TripParts'
import { DashboardSection, DashboardTable, NothingToShow } from './DashboardSection'

/**
 * AC7 to AC9: today's trips or the future ones, by scheduled start, each with its booked seats, vehicle and driver; a
 * scheduled trip without a vehicle or a driver is flagged. Future trips also show their date.
 */
export function TripsTable({ title, trips, withDate, empty }: {
  title: string
  trips: DashboardTrip[]
  withDate: boolean
  empty: string
}) {
  const head = [...(withDate ? ['Date'] : []), 'Time', 'Trip', 'State', 'Seats', 'Vehicle', 'Driver']
  return (
    <DashboardSection title={title} count={trips.length}>
      {trips.length === 0 ? (
        <NothingToShow text={empty} />
      ) : (
        <DashboardTable label={title} head={head}>
          {trips.map((trip) => (
            <tr key={trip.id} className={missingText(trip) ? 'bg-brand-yellow/10' : undefined}>
              {withDate && <td className="px-5 py-3 whitespace-nowrap text-gray-700">{formatDay(trip.scheduledStart)}</td>}
              <td className="px-5 py-3 whitespace-nowrap text-gray-700">
                {formatTime(trip.scheduledStart)}–{formatTime(trip.scheduledEnd)}
              </td>
              <td className="px-5 py-3">
                <Link
                  to="/operator/trips/$tripId"
                  params={{ tripId: trip.id }}
                  className="font-semibold text-brand-navy hover:underline"
                >
                  {trip.title}
                </Link>
                {trip.hubName && <span className="block text-xs text-gray-500">From {trip.hubName}</span>}
              </td>
              <td className="px-5 py-3">
                <StateTag state={trip.state} />
              </td>
              <td className="px-5 py-3 whitespace-nowrap text-gray-700">
                {trip.bookedSeats}/{trip.capacity}
              </td>
              <td className="px-5 py-3 text-gray-700">
                {trip.vehicleCode ?? <Missing flagged={trip.missingVehicle} />}
              </td>
              <td className="px-5 py-3 text-gray-700">
                {trip.driverName ?? <Missing flagged={trip.missingDriver} />}
                {missingText(trip) && (
                  <span className="mt-1 block text-xs font-semibold text-red-800">{missingText(trip)}</span>
                )}
              </td>
            </tr>
          ))}
        </DashboardTable>
      )}
    </DashboardSection>
  )
}

/** "None" in red while the trip can still get one; a dash on a trip that no longer can. */
function Missing({ flagged }: { flagged: boolean }) {
  return flagged ? <span className="font-semibold text-red-800">None</span> : <span className="text-gray-400">—</span>
}

/** AC9: what the trip still needs, or null. */
function missingText(trip: DashboardTrip): string | null {
  if (trip.missingVehicle && trip.missingDriver) return 'Missing a vehicle and a driver'
  if (trip.missingVehicle) return 'Missing a vehicle'
  if (trip.missingDriver) return 'Missing a driver'
  return null
}
