import { createFileRoute } from '@tanstack/react-router'
import { TripSearchPage } from '../../pages/tourist/TripSearchPage'

/** The tourist's home is the trip search (SCRUM-58). */
export const Route = createFileRoute('/tourist/')({
  component: TripSearchPage,
})
