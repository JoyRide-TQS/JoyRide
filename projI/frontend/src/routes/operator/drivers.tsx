import { createFileRoute } from '@tanstack/react-router'
import { DriversPage } from '../../pages/operator/DriversPage'

/** The drivers of the operator's company (SCRUM-53). */
export const Route = createFileRoute('/operator/drivers')({
  component: DriversPage,
})
