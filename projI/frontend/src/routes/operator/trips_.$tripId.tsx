import { createFileRoute } from '@tanstack/react-router'
import { TripDetailsPage } from '../../pages/operator/TripDetailsPage'

/** A trip's own page, opened from the operator's list of trips (SCRUM-54); not nested in the list's page. */
export const Route = createFileRoute('/operator/trips_/$tripId')({
  component: TripDetailsPage,
})
