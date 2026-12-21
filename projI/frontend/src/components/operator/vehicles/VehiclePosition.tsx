import type { Vehicle } from '../../../types/operator'
import { fullTime } from '../../../utils/healthFormat'
import { formatRelative } from '../../../utils/relativeTime'

/** WGS84 degrees with 5 decimals: about one metre, enough to find a vehicle. */
function coordinate(value: number): string {
  return value.toFixed(5)
}

/**
 * Where the vehicle is now, from its telemetry (SCRUM-429): its coordinates, whether it is locked, and how old the
 * last reading is. The vehicles page keeps asking again (utils/vehicleTelemetry), so the position follows a vehicle
 * on a trip.
 */
export function VehiclePosition({ vehicle, now }: { vehicle: Vehicle; now: Date }) {
  if (vehicle.latitude === null || vehicle.longitude === null) {
    return <span className="text-gray-500">No position</span>
  }
  const lock = vehicle.locked === null ? null : vehicle.locked ? 'Locked' : 'Unlocked'
  return (
    <span className="block">
      <span className="block font-mono text-xs text-gray-700">
        {coordinate(vehicle.latitude)}, {coordinate(vehicle.longitude)}
      </span>
      {lock && <span className="block text-xs text-gray-500">{lock}</span>}
      {vehicle.lastTelemetryAt && (
        <span className="block text-xs text-gray-500" title={fullTime(vehicle.lastTelemetryAt)}>
          Updated {formatRelative(vehicle.lastTelemetryAt, now)}
        </span>
      )}
    </span>
  )
}
