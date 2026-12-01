import { Link } from '@tanstack/react-router'
import type { RevenueDay, RevenueTrip, RevenueVehicle } from '../../../types/operator'
import { formatDay, formatPrice, formatTime, vehicleLabel } from '../../../utils/tripFormat'
import { DashboardSection, DashboardTable } from '../dashboard/DashboardSection'
import { dayLabel } from '../../../utils/revenueDays'

const amountCell = 'px-5 py-3 text-right font-semibold whitespace-nowrap tabular-nums'

/** A signed amount; refunds bigger than the money received show in red. */
function Amount({ value }: { value: number }) {
  return <span className={value < 0 ? 'text-red-700' : 'text-brand-navy'}>{formatPrice(value)}</span>
}

/** AC1, AC6: each day with money, oldest first: what was received, refunded and the difference. */
export function RevenueByDay({ days }: { days: RevenueDay[] }) {
  return (
    <DashboardTable
      label="Revenue by day"
      head={[{ text: 'Day' }, { text: 'Received' }, { text: 'Refunded' }, { text: 'Revenue' }]}
    >
      {days.map((day) => (
        <tr key={day.day}>
          <td className="px-5 py-3 font-medium text-brand-navy">{dayLabel(day.day)}</td>
          <td className={amountCell}>{formatPrice(day.received)}</td>
          <td className={amountCell}>{day.refunded > 0 ? `− ${formatPrice(day.refunded)}` : formatPrice(0)}</td>
          <td className={amountCell}>
            <Amount value={day.revenue} />
          </td>
        </tr>
      ))}
    </DashboardTable>
  )
}

/** AC2: each trip with its route, date and departure time (Lisbon), the highest revenue first. */
export function RevenueByTrip({ trips }: { trips: RevenueTrip[] }) {
  return (
    <DashboardSection id="revenue-trips" title="By trip" count={trips.length}>
      <DashboardTable
        label="Revenue by trip"
        head={[{ text: 'Trip' }, { text: 'Date' }, { text: 'Departure' }, { text: 'Vehicle' }, { text: 'Revenue' }]}
      >
        {trips.map((trip) => (
          <tr key={trip.tripId}>
            <td className="px-5 py-3">
              <Link
                to="/operator/trips/$tripId"
                params={{ tripId: trip.tripId }}
                className="font-semibold text-brand-navy hover:underline"
              >
                {trip.title}
              </Link>
              {trip.departure && (
                <p className="text-xs text-gray-500">
                  {trip.departure} → {trip.arrival}
                </p>
              )}
            </td>
            <td className="px-5 py-3 whitespace-nowrap">{formatDay(trip.scheduledStart)}</td>
            <td className="px-5 py-3 tabular-nums">{formatTime(trip.scheduledStart)}</td>
            <td className="px-5 py-3">{trip.vehicleCode ?? <span className="text-gray-500">None</span>}</td>
            <td className={amountCell}>
              <Amount value={trip.revenue} />
            </td>
          </tr>
        ))}
      </DashboardTable>
    </DashboardSection>
  )
}

/** AC3: each vehicle with its code and type, the highest revenue first; trips that lost their vehicle together. */
export function RevenueByVehicle({ vehicles }: { vehicles: RevenueVehicle[] }) {
  return (
    <DashboardSection id="revenue-vehicles" title="By vehicle" count={vehicles.length}>
      <DashboardTable label="Revenue by vehicle" head={[{ text: 'Vehicle' }, { text: 'Type' }, { text: 'Revenue' }]}>
        {vehicles.map((vehicle) => (
          <tr key={vehicle.vehicleId ?? 'no-vehicle'}>
            <td className="px-5 py-3 font-semibold text-brand-navy">
              {vehicle.code ?? <span className="font-normal text-gray-500">No vehicle (taken out of service)</span>}
            </td>
            <td className="px-5 py-3">{vehicle.type ? vehicleLabel(vehicle.type) : '—'}</td>
            <td className={amountCell}>
              <Amount value={vehicle.revenue} />
            </td>
          </tr>
        ))}
      </DashboardTable>
    </DashboardSection>
  )
}
