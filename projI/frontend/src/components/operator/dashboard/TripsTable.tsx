import { Fragment } from 'react'
import { Link } from '@tanstack/react-router'
import type { DashboardTrip } from '../../../types/operator'
import { dayHeading, formatRelative } from '../../../utils/relativeTime'
import { formatTime, isoDay } from '../../../utils/tripFormat'
import { SeatIcon, VehicleIcon } from '../../tourist/icons'
import { StateTag } from '../trips/TripParts'
import { DashboardSection, DashboardTable, Meter, NothingToShow } from './DashboardSection'
import { AlertIcon, PersonIcon } from './icons'

interface TripsTableProps {
  id: string
  title: string
  trips: DashboardTrip[]
  /** Future trips are grouped under the heading of their day */
  groupByDay: boolean
  empty: string
  now: Date
}

/**
 * AC7 to AC9: today's trips or the future ones, by scheduled start, with their booked seats out of their capacity,
 * vehicle and driver. A scheduled trip without a vehicle or a driver shows a warning sign in the empty cell.
 */
export function TripsTable({ id, title, trips, groupByDay, empty, now }: TripsTableProps) {
  const columns = 6
  return (
    <DashboardSection id={id} title={title} count={trips.length}>
      {trips.length === 0 ? (
        <NothingToShow title={empty} />
      ) : (
        <DashboardTable
          label={title}
          head={[
            { text: 'Time' },
            { text: 'Trip' },
            { text: 'Status' },
            { text: 'Seats', icon: <SeatIcon /> },
            { text: 'Vehicle', icon: <VehicleIcon className="h-4 w-4" /> },
            { text: 'Driver', icon: <PersonIcon /> },
          ]}
        >
          {trips.map((trip, index) => {
            const newDay =
              groupByDay && (index === 0 || isoDay(trips[index - 1].scheduledStart) !== isoDay(trip.scheduledStart))
            return (
              <Fragment key={trip.id}>
                {newDay && (
                  <tr className="bg-gray-50">
                    <th colSpan={columns} scope="colgroup" className="px-5 py-2 text-sm font-semibold text-brand-navy">
                      {dayHeading(trip.scheduledStart, now)}
                    </th>
                  </tr>
                )}
                <TripRow trip={trip} now={now} />
              </Fragment>
            )
          })}
        </DashboardTable>
      )}
    </DashboardSection>
  )
}

function TripRow({ trip, now }: { trip: DashboardTrip; now: Date }) {
  const full = trip.bookedSeats >= trip.capacity
  const upcoming = trip.state === 'SCHEDULED' && new Date(trip.scheduledStart).getTime() > now.getTime()
  return (
    <tr className={trip.missingVehicle || trip.missingDriver ? 'bg-brand-yellow/10' : undefined}>
      <td className="px-5 py-3 whitespace-nowrap">
        <span className="font-semibold text-brand-navy">
          {formatTime(trip.scheduledStart)}–{formatTime(trip.scheduledEnd)}
        </span>
        {upcoming && <span className="ml-2 text-xs text-gray-500">{formatRelative(trip.scheduledStart, now)}</span>}
      </td>
      <td className="px-5 py-3">
        <Link
          to="/operator/trips/$tripId"
          params={{ tripId: trip.id }}
          title={trip.hubName ?? undefined}
          className="font-semibold text-brand-navy hover:underline"
        >
          {trip.title}
        </Link>
      </td>
      <td className="px-5 py-3">
        <StateTag state={trip.state} />
      </td>
      <td className="px-5 py-3 text-gray-700">
        <Meter
          value={trip.bookedSeats}
          max={trip.capacity}
          tone={full ? 'bg-brand-orange' : 'bg-brand-navy'}
          label={`${trip.bookedSeats}/${trip.capacity}`}
        />
      </td>
      <td className="px-5 py-3 text-gray-700">
        {trip.vehicleCode ?? <Unassigned trip={trip} flagged={trip.missingVehicle} what="vehicle" />}
      </td>
      <td className="px-5 py-3 text-gray-700">
        {trip.driverName ?? <Unassigned trip={trip} flagged={trip.missingDriver} what="driver" />}
      </td>
    </tr>
  )
}

/** AC9: a warning sign that opens the trip to assign one, while it can still get one; a dash once it cannot. */
function Unassigned({ trip, flagged, what }: { trip: DashboardTrip; flagged: boolean; what: 'vehicle' | 'driver' }) {
  if (!flagged) return <span className="text-gray-400">—</span>
  return (
    <Link
      to="/operator/trips/$tripId"
      params={{ tripId: trip.id }}
      title={`No ${what}: assign one`}
      className="inline-flex items-center gap-1 font-semibold text-red-800 hover:underline"
    >
      <AlertIcon />
      <span className="sr-only">No {what}: assign one</span>
      <span aria-hidden="true">Assign</span>
    </Link>
  )
}
