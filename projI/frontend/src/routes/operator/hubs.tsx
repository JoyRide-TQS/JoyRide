import { createFileRoute } from '@tanstack/react-router'
import { HubsPage } from '../../pages/operator/HubsPage'

/** The hubs of the operator's company (SCRUM-50). */
export const Route = createFileRoute('/operator/hubs')({
  component: HubsPage,
})
