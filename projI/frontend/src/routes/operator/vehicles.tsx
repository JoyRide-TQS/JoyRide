import { createFileRoute } from '@tanstack/react-router'
import { VehiclesPage } from '../../pages/operator/VehiclesPage'
import type { VehicleState } from '../../types/operator'
import { VEHICLE_STATES } from '../../utils/vehicleStates'

interface VehiclesSearch {
  state?: VehicleState
}

/** The fleet of the operator's company (SCRUM-51); ?state=INACTIVE shows only the vehicles in that state. */
export const Route = createFileRoute('/operator/vehicles')({
  validateSearch: (search: Record<string, unknown>): VehiclesSearch => ({
    // An unknown state in the URL shows the whole fleet
    state: VEHICLE_STATES.find((state) => state === search.state),
  }),
  component: VehiclesPage,
})
