import { createFileRoute } from '@tanstack/react-router'
import { TripBookingPage } from '../../pages/tourist/TripBookingPage'

/** A trip's own page, opened from the search, where the tourist books seats on it (SCRUM-59). */
export const Route = createFileRoute('/tourist/trips/$tripId')({
  component: TripBookingPage,
})
