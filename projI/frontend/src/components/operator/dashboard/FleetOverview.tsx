import type { DashboardVehicle, VehicleState } from '../../../types/operator'
import { formatDeadline } from '../../../utils/maintenance'
import { formatRelative } from '../../../utils/relativeTime'
import { vehicleLabel } from '../../../utils/tripFormat'
import { STATE_BADGES, STATE_LABELS, VEHICLE_STATES } from '../../../utils/vehicleStates'
import { PinIcon } from '../../tourist/icons'
import { DashboardSection, DashboardTable, Meter, NothingToShow } from './DashboardSection'
import { BatteryIcon, SignalIcon } from './icons'

const energyFormat = new Intl.NumberFormat('en-GB', { maximumFractionDigits: 1 })

/** Below this a vehicle cannot be assigned to a trip (joyride.trips.min-energy-level in the backend). */
const LOW_ENERGY = 20

/** AC3: the number of vehicles in each state, retired ones included; states with none are greyed out. */
export function VehicleCounts({ counts }: { counts: Record<VehicleState, number> }) {
  return (
    <ul aria-label="Vehicles per state" className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-6">
      {VEHICLE_STATES.map((state) => {
        const count = counts[state] ?? 0
        return (
          <li key={state} className={`border px-4 py-3 ${count > 0 ? 'border-gray-200 bg-white' : 'border-gray-100 bg-gray-50'}`}>
            <span className={`text-3xl font-bold ${count > 0 ? 'text-brand-navy' : 'text-gray-300'}`}>{count}</span>
            <span className="mt-1 flex items-center gap-2 text-sm text-gray-600">
              <span aria-hidden="true" className={`h-2.5 w-2.5 shrink-0 ${STATE_BADGES[state].split(' ')[0]}`} />
              {STATE_LABELS[state]}
            </span>
          </li>
        )
      })}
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
  now,
}: {
  vehicles: DashboardVehicle[]
  counts: Record<VehicleState, number>
  hideRetired: boolean
  onHideRetiredChange: (hide: boolean) => void
  now: Date
}) {
  const shown = hideRetired ? vehicles.filter((vehicle) => vehicle.state !== 'RETIRED') : vehicles
  return (
    <DashboardSection
      id="vehicles"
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
          Hide retired
          {counts.RETIRED > 0 && <span className="text-gray-500">({counts.RETIRED})</span>}
        </label>
      }
    >
      <VehicleCounts counts={counts} />
      {shown.length === 0 ? (
        <NothingToShow title={vehicles.length === 0 ? 'No vehicles' : 'Only retired vehicles'} />
      ) : (
        <DashboardTable label="Vehicles" head={[
            { text: 'Vehicle' },
            { text: 'Status' },
            { text: 'Hub', icon: <PinIcon className="h-4 w-4" /> },
            { text: 'Energy', icon: <BatteryIcon /> },
            { text: 'Last seen', icon: <SignalIcon /> },
          ]}>
          {shown.map((vehicle) => (
            <tr key={vehicle.id} className={vehicle.state === 'RETIRED' ? 'text-gray-400' : undefined}>
              <td className="px-5 py-3">
                <span className="block font-semibold text-brand-navy">{vehicle.code}</span>
                {vehicle.type && <span className="block text-xs text-gray-500">{vehicleLabel(vehicle.type)}</span>}
              </td>
              <td className="px-5 py-3">
                <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${STATE_BADGES[vehicle.state]}`}>
                  {STATE_LABELS[vehicle.state]}
                </span>
              </td>
              <td className="px-5 py-3 text-gray-700">{vehicle.hubName ?? '—'}</td>
              <td className="px-5 py-3 text-gray-700">
                {vehicle.energyLevel === null ? (
                  <span className="text-gray-400">—</span>
                ) : (
                  <Meter
                    value={vehicle.energyLevel}
                    max={100}
                    tone={energyTone(vehicle.energyLevel)}
                    label={`${energyFormat.format(vehicle.energyLevel)}%`}
                  />
                )}
              </td>
              <td className="px-5 py-3 text-gray-600">
                {vehicle.lastTelemetryAt ? (
                  <span title={formatDeadline(vehicle.lastTelemetryAt)}>{formatRelative(vehicle.lastTelemetryAt, now)}</span>
                ) : (
                  <span className="text-gray-400" title="No telemetry yet">—</span>
                )}
              </td>
            </tr>
          ))}
        </DashboardTable>
      )}
    </DashboardSection>
  )
}

function energyTone(level: number): string {
  if (level < LOW_ENERGY) return 'bg-red-600'
  if (level < 50) return 'bg-brand-yellow'
  return 'bg-emerald-600'
}
