import type { Vehicle, VehicleState } from '../../../types/operator'
import { STATE_LABELS, VEHICLE_STATES } from '../../../utils/vehicleStates'

interface VehicleStateFilterProps {
  vehicles: Vehicle[]
  selected?: VehicleState
  onSelect: (state: VehicleState | undefined) => void
}

/** "All" and one choice per state, with how many vehicles are in it; the selected one is navy. */
export function VehicleStateFilter({ vehicles, selected, onSelect }: VehicleStateFilterProps) {
  const counts = new Map<VehicleState, number>()
  for (const vehicle of vehicles) counts.set(vehicle.state, (counts.get(vehicle.state) ?? 0) + 1)
  const choices: { state?: VehicleState; label: string; count: number }[] = [
    { label: 'All', count: vehicles.length },
    ...VEHICLE_STATES.filter((state) => counts.has(state) || state === selected).map((state) => ({
      state,
      label: STATE_LABELS[state],
      count: counts.get(state) ?? 0,
    })),
  ]

  return (
    <div role="group" aria-label="Filter by state" className="mt-8 flex flex-wrap gap-2">
      {choices.map((choice) => {
        const active = choice.state === selected
        return (
          <button
            key={choice.label}
            type="button"
            aria-pressed={active}
            onClick={() => onSelect(choice.state)}
            className={`clip-corners flex items-center gap-2 border px-3 py-1.5 text-sm font-medium ${
              active
                ? 'border-brand-navy bg-brand-navy text-white'
                : 'border-gray-300 bg-white text-brand-navy hover:bg-gray-50'
            }`}
          >
            {choice.label}
            <span className={`text-xs ${active ? 'text-white/75' : 'text-gray-500'}`}>{choice.count}</span>
          </button>
        )
      })}
    </div>
  )
}
