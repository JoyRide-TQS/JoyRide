import { createFileRoute } from '@tanstack/react-router'
import { VehiclesPage } from '../../pages/operator/VehiclesPage'
import type { VehicleState } from '../../types/operator'
import { VEHICLE_STATES } from '../../utils/vehicleStates'

interface VehiclesSearch {
  state?: VehicleState
  /** A problem report: its vehicle is highlighted and a ticket for it starts from the report (SCRUM-65) */
  report?: string
}

/** The fleet of the operator's company (SCRUM-51); ?state=INACTIVE shows only the vehicles in that state. */
export const Route = createFileRoute('/operator/vehicles')({
  validateSearch: (search: Record<string, unknown>): VehiclesSearch => ({
    // An unknown state in the URL shows the whole fleet
    state: VEHICLE_STATES.find((state) => state === search.state),
    report: typeof search.report === 'string' ? search.report : undefined,
  }),
  component: VehiclesPage,
})
