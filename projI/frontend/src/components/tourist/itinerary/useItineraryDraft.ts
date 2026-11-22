import { useQuery } from '@tanstack/react-query'
import { getDraft, itineraryKeys } from '../../../services/itineraries'

/** The itinerary the tourist is building (SCRUM-60); `data` is null when there is none. Shared by every user of it. */
export function useItineraryDraft() {
  return useQuery({ queryKey: itineraryKeys.draft, queryFn: ({ signal }) => getDraft(signal) })
}
