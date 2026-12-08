import type { Vehicle } from '../../../types/operator'
import { fullTime } from '../../../utils/healthFormat'
import { faultBadge, faultName } from '../../../utils/vehicleFaults'
import { formatRelative } from '../../../utils/relativeTime'

/**
 * The fault the vehicle reports through the telemetry (SCRUM-264), if any. It is only shown: the vehicle keeps its
 * state, and the operator decides whether to open a maintenance ticket.
 */
export function VehicleFault({ vehicle, now }: { vehicle: Vehicle; now: Date }) {
  if (!vehicle.faultCode) return null
  const severity = vehicle.faultSeverity === 'CRITICAL' ? 'Critical fault' : 'Fault'
  return (
    <span className="mt-1 block">
      <span
        className={`inline-block px-2 py-0.5 text-xs font-semibold ${faultBadge(vehicle.faultSeverity)}`}
        title={vehicle.faultSince ? fullTime(vehicle.faultSince) : undefined}
      >
        {severity}: {faultName(vehicle.faultCode)}
      </span>
      {vehicle.faultSince && (
        <span className="block text-xs text-gray-500">Reported {formatRelative(vehicle.faultSince, now)}</span>
      )}
    </span>
  )
}
