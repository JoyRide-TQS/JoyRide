import { createFileRoute } from '@tanstack/react-router'
import { HubDetailsPage } from '../../pages/operator/HubDetailsPage'

/** A hub's own page, opened from the operator's list of hubs (SCRUM-50); not nested in the list's page. */
export const Route = createFileRoute('/operator/hubs_/$hubId')({
  component: HubDetailsPage,
})
