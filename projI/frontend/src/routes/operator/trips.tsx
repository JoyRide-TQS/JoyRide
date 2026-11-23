import { createFileRoute } from '@tanstack/react-router'
import { TripsPage } from '../../pages/operator/TripsPage'

/** The pre-planned trips of the operator's company (SCRUM-54). */
export const Route = createFileRoute('/operator/trips')({
  component: TripsPage,
})
