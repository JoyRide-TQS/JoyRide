import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { addItineraryTrip, itineraryKeys, substituteItineraryTrip } from '../../../services/itineraries'

/**
 * Picking a trip in the search for the itinerary (SCRUM-60): adds it, or puts it in place of the trip `replace`
 * (AC10), for the itinerary's seats, then goes back to the itinerary. A refusal (BR11–BR13, BR33) is the mutation's
 * error, with the API's reason.
 */
export function usePickTrip(replace: string | undefined) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  return useMutation({
    mutationFn: (tripId: string) => (replace ? substituteItineraryTrip(replace, tripId) : addItineraryTrip(tripId)),
    onSuccess: (itinerary) => {
      queryClient.setQueryData(itineraryKeys.draft, itinerary)
      void navigate({ to: '/tourist/itinerary' })
    },
  })
}
