import { createFileRoute } from '@tanstack/react-router'
import { TripSearchPage } from '../../pages/tourist/TripSearchPage'
import { parseTripSearchPage } from '../../services/trips'

/**
 * The tourist's home is the trip search (SCRUM-58); its filters live in the URL, so a search can be reloaded. With
 * `replace`, the tourist is choosing a substitute for a trip of their itinerary (SCRUM-60).
 */
export const Route = createFileRoute('/tourist/')({
  validateSearch: parseTripSearchPage,
  component: TripSearchPage,
})
