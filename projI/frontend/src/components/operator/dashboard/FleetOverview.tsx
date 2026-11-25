import type { DashboardVehicle, VehicleState } from '../../../types/operator'
import { formatDeadline } from '../../../utils/maintenance'
import { vehicleLabel } from '../../../utils/tripFormat'
import { STATE_BADGES, STATE_LABELS, VEHICLE_STATES } from '../../../utils/vehicleStates'
import { DashboardSection, DashboardTable, NothingToShow } from './DashboardSection'

const energyFormat = new Intl.NumberFormat('en-GB', { maximumFractionDigits: 1 })

/** AC3: the number of vehicles in each state, retired ones included. */
export function VehicleCounts({ counts }: { counts: Record<VehicleState, number> }) {
  return (
    <ul aria-label="Vehicles per state" className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-6">
      {VEHICLE_STATES.map((state) => (
        <li key={state} className="border border-gray-200 bg-white px-4 py-3">
          <span className={`inline-block px-2 py-0.5 text-xs font-semibold ${STATE_BADGES[state]}`}>
            {STATE_LABELS[state]}
          </span>
          <span className="mt-2 block text-3xl font-bold text-brand-navy">{counts[state] ?? 0}</span>
        </li>
      ))}
    </ul>
  )
}

/**
 * AC4 to AC6: the company's vehicles by code, with the retired ones hidden while "Hide retired vehicles" is on (the
 * default). The data does not change when the option does: the dashboard already has them.
 */
export function VehicleList({
  vehicles,
  counts,
  hideRetired,
  onHideRetiredChange,
}: {
  vehicles: DashboardVehicle[]
  counts: Record<VehicleState, number>
  hideRetired: boolean
  onHideRetiredChange: (hide: boolean) => void
}) {
  const shown = hideRetired ? vehicles.filter((vehicle) => vehicle.state !== 'RETIRED') : vehicles
  return (
    <DashboardSection
      title="Vehicles"
      count={shown.length}
      action={
        <label className="flex items-center gap-2 text-sm font-medium text-brand-navy">
          <input
            type="checkbox"
            checked={hideRetired}
            onChange={(event) => onHideRetiredChange(event.target.checked)}
            className="h-4 w-4 accent-brand-navy"
          />
          Hide retired vehicles
        </label>
      }
    >
      <VehicleCounts counts={counts} />
      {shown.length === 0 ? (
        <NothingToShow
          text={vehicles.length === 0 ? 'No vehicles to display.' : 'No vehicles to display: they are all retired.'}
        />
      ) : (
        <DashboardTable label="Vehicles" head={['Code', 'Type', 'State', 'Hub', 'Energy', 'Last telemetry']}>
          {shown.map((vehicle) => (
            <tr key={vehicle.id}>
              <td className="px-5 py-3 font-semibold text-brand-navy">{vehicle.code}</td>
              <td className="px-5 py-3 text-gray-700">{vehicle.type ? vehicleLabel(vehicle.type) : '—'}</td>
              <td className="px-5 py-3">
                <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${STATE_BADGES[vehicle.state]}`}>
                  {STATE_LABELS[vehicle.state]}
                </span>
              </td>
              <td className="px-5 py-3 text-gray-700">{vehicle.hubName ?? '—'}</td>
              <td className="px-5 py-3 text-gray-700">
                {vehicle.energyLevel === null ? '—' : `${energyFormat.format(vehicle.energyLevel)}%`}
              </td>
              <td className="px-5 py-3 text-gray-600">
                {vehicle.lastTelemetryAt ? formatDeadline(vehicle.lastTelemetryAt) : 'No telemetry yet'}
              </td>
            </tr>
          ))}
        </DashboardTable>
      )}
    </DashboardSection>
  )
}
