import { createFileRoute } from '@tanstack/react-router'
import { OperatorDashboardPage } from '../../pages/operator/OperatorDashboardPage'

interface DashboardSearch {
  hubId?: string
}

/** The operator's dashboard (SCRUM-69); ?hubId= shows only the data of that hub (AC12). */
export const Route = createFileRoute('/operator/dashboard')({
  validateSearch: (search: Record<string, unknown>): DashboardSearch => ({
    hubId: typeof search.hubId === 'string' && search.hubId !== '' ? search.hubId : undefined,
  }),
  component: OperatorDashboardPage,
})
