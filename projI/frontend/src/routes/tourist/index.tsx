import { createFileRoute } from '@tanstack/react-router'
import { TripSearchPage } from '../../pages/tourist/TripSearchPage'
import { parseTripSearch } from '../../services/trips'

/** The tourist's home is the trip search (SCRUM-58); its filters live in the URL, so a search can be reloaded. */
export const Route = createFileRoute('/tourist/')({
  validateSearch: parseTripSearch,
  component: TripSearchPage,
})
