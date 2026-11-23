import { createFileRoute } from '@tanstack/react-router'
import { ItineraryPage } from '../../pages/tourist/ItineraryPage'

/** The itinerary the tourist is building, from one or several companies (SCRUM-60). */
export const Route = createFileRoute('/tourist/itinerary')({
  component: ItineraryPage,
})
