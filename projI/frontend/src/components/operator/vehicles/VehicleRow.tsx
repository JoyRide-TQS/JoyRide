import { VehicleTypeIcon } from '../../shared/icons'
import type { Vehicle } from '../../../types/operator'
import { TICKET_VEHICLE_STATES } from '../../../utils/maintenance'
import { licenceText } from '../../../utils/licence'
import { STATE_BADGES, STATE_LABELS, vehicleActions, type VehicleAction } from '../../../utils/vehicleStates'
import { secondaryButton } from '../../shared/ui'
import { EnergyLevel } from './EnergyLevel'
import { VehicleFault } from './VehicleFault'
import { VehiclePosition } from './VehiclePosition'

interface VehicleRowProps {
  vehicle: Vehicle
  hubName?: string
  /** Labels of the vehicle's type and energy type, from the backend's lists */
  typeLabel?: string
  energyLabel?: string
  /** Pointed out, e.g. the vehicle of a problem report (SCRUM-65) */
  highlighted: boolean
  /** A state change of this vehicle is on its way */
  pending: boolean
  onAction: (action: VehicleAction) => void
  onEdit: () => void
  onOpenTicket: () => void
  /** For "Reported 5 min ago" next to a fault, and "Updated 10 s ago" under the position */
  now: Date
}

/**
 * One vehicle of the fleet: what it is, where it is kept and where it is now, its energy and state, and what the
 * operator can do.
 */
export function VehicleRow({
  vehicle,
  hubName,
  typeLabel,
  energyLabel,
  highlighted,
  pending,
  onAction,
  onEdit,
  onOpenTicket,
  now,
}: VehicleRowProps) {
  const actions = vehicleActions(vehicle)
  const details = [energyLabel, vehicle.licenceCategory && licenceText(vehicle.licenceCategory)].filter(Boolean)
  return (
    <tr className={`${vehicle.state === 'RETIRED' ? 'text-gray-400' : ''} ${highlighted ? 'bg-brand-yellow/15' : ''}`}>
      <td className="px-5 py-4">
        <div className="flex items-center gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center bg-brand-yellow/25 text-brand-navy">
            {vehicle.type ? <VehicleTypeIcon type={vehicle.type} className="h-5 w-5" /> : null}
          </span>
          <span>
            <span className="block font-semibold text-brand-navy">{vehicle.code}</span>
            <span className="block text-gray-500">{typeLabel ?? 'No type'}</span>
            {vehicle.description && (
              <span className="block max-w-xs truncate text-xs text-gray-500" title={vehicle.description}>
                {vehicle.description}
              </span>
            )}
          </span>
        </div>
      </td>
      <td className="px-5 py-4 text-gray-600">
        <span className="block">{vehicle.seatCapacity === null ? '—' : seatsText(vehicle.seatCapacity)}</span>
        <span className="block text-xs text-gray-500">{details.join(' · ') || 'No details'}</span>
      </td>
      <td className="px-5 py-4 text-gray-600">{hubName ?? '—'}</td>
      <td className="px-5 py-4">
        <VehiclePosition vehicle={vehicle} now={now} />
      </td>
      <td className="px-5 py-4">
        <EnergyLevel level={vehicle.energyLevel} />
      </td>
      <td className="px-5 py-4">
        <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${STATE_BADGES[vehicle.state]}`}>
          {STATE_LABELS[vehicle.state]}
        </span>
        {vehicle.state === 'UNDER_MAINTENANCE' && !vehicle.repairable && (
          <span className="mt-1 block text-xs text-gray-500">Not repairable</span>
        )}
        <VehicleFault vehicle={vehicle} now={now} />
      </td>
      <td className="px-5 py-4">
        <div className="flex flex-wrap justify-end gap-2">
          {actions.map((action) => (
            <button
              key={action.label}
              type="button"
              disabled={pending}
              onClick={() => onAction(action)}
              aria-label={`${action.label} ${vehicle.code}`}
              className={`${secondaryButton} px-3 py-1.5 text-xs`}
            >
              {action.label}
            </button>
          ))}
          {TICKET_VEHICLE_STATES.includes(vehicle.state) && (
            <button
              type="button"
              disabled={pending}
              onClick={onOpenTicket}
              aria-label={`Open a maintenance ticket for ${vehicle.code}`}
              className={`${secondaryButton} px-3 py-1.5 text-xs`}
            >
              Open ticket
            </button>
          )}
          {vehicle.state === 'RETIRED' ? (
            <span className="text-xs text-gray-400">No changes possible</span>
          ) : (
            <button
              type="button"
              disabled={pending}
              onClick={onEdit}
              aria-label={`Edit ${vehicle.code}`}
              className={`${secondaryButton} px-3 py-1.5 text-xs`}
            >
              Edit
            </button>
          )}
        </div>
      </td>
    </tr>
  )
}

function seatsText(seats: number): string {
  return seats === 1 ? '1 seat' : `${seats} seats`
}
