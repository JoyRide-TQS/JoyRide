import { createFileRoute } from '@tanstack/react-router'
import { MaintenancePage } from '../../pages/operator/MaintenancePage'
import type { MaintenanceTicketState } from '../../types/operator'
import { TICKET_STATES } from '../../utils/maintenance'

interface MaintenanceSearch {
  state?: MaintenanceTicketState
}

/** The maintenance tickets of the operator's company (SCRUM-66); ?state=CLOSED shows only the tickets in that state. */
export const Route = createFileRoute('/operator/maintenance')({
  validateSearch: (search: Record<string, unknown>): MaintenanceSearch => ({
    // An unknown state in the URL shows the open tickets
    state: TICKET_STATES.find((state) => state === search.state),
  }),
  component: MaintenancePage,
})
