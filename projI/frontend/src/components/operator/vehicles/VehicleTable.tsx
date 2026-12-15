import { optionLabel, useVehicleOptions } from '../../../hooks/useVehicleOptions'
import { useNow } from '../../../hooks/useNow'
import type { Vehicle } from '../../../types/operator'
import type { VehicleAction } from '../../../utils/vehicleStates'
import { VehicleRow } from './VehicleRow'
import { tableHead } from '../ui'

interface VehicleTableProps {
  vehicles: Vehicle[]
  /** Hub id to name; a hub missing from it shows as a dash */
  hubNames: Map<string, string>
  /** The vehicle whose state change is on its way, if any */
  pendingId?: string
  /** The vehicle to point out, e.g. the one of a problem report (SCRUM-65) */
  highlightedId?: string
  /** The list is being reloaded */
  busy: boolean
  onAction: (vehicle: Vehicle, action: VehicleAction) => void
  onEdit: (vehicle: Vehicle) => void
  /** Opens a maintenance ticket for the vehicle (SCRUM-66) */
  onOpenTicket: (vehicle: Vehicle) => void
}

/** The fleet as a table, one row per vehicle; the type and energy labels come from the backend. */
export function VehicleTable({
  vehicles,
  hubNames,
  pendingId,
  highlightedId,
  busy,
  onAction,
  onEdit,
  onOpenTicket,
}: VehicleTableProps) {
  const options = useVehicleOptions()
  const now = new Date(useNow(30_000))
  return (
    <div className="mt-6 overflow-x-auto border border-gray-200 bg-white">
      <table className="w-full min-w-[68rem] text-left text-sm" aria-busy={busy}>
        <thead className={tableHead}>
          <tr>
            <th scope="col" className="px-5 py-3">Vehicle</th>
            <th scope="col" className="px-5 py-3">Details</th>
            <th scope="col" className="px-5 py-3">Hub</th>
            <th scope="col" className="px-5 py-3">Position</th>
            <th scope="col" className="px-5 py-3">Energy</th>
            <th scope="col" className="px-5 py-3">State</th>
            <th scope="col" className="px-5 py-3 text-right">
              <span className="sr-only">Actions</span>
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {vehicles.map((vehicle) => (
            <VehicleRow
              key={vehicle.id}
              vehicle={vehicle}
              hubName={vehicle.hubId ? hubNames.get(vehicle.hubId) : undefined}
              typeLabel={vehicle.type ? optionLabel(options.types.data, vehicle.type) : undefined}
              energyLabel={vehicle.energyType ? optionLabel(options.energyTypes.data, vehicle.energyType) : undefined}
              highlighted={highlightedId === vehicle.id}
              pending={pendingId === vehicle.id}
              onAction={(action) => onAction(vehicle, action)}
              onEdit={() => onEdit(vehicle)}
              onOpenTicket={() => onOpenTicket(vehicle)}
              now={now}
            />
          ))}
        </tbody>
      </table>
    </div>
  )
}
