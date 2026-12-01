import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'
import { apiErrorMessage } from '../../../services/ApiError'
import { addItineraryTrip, itineraryKeys, startItinerary } from '../../../services/itineraries'
import type { TripDetails } from '../../../types/trip'
import { seatsLabel } from '../../../utils/tripFormat'
import { useItineraryDraft } from '../../../hooks/useItineraryDraft'

interface AddToItineraryProps {
  trip: TripDetails
  /** Seats chosen on the trip page: the group of a new itinerary */
  seats: number
}

/**
 * On a trip's page (SCRUM-60): adds the trip to the tourist's itinerary, starting one for the chosen seats when there
 * is none. Then opens the itinerary; a refusal (BR11–BR13, BR33) shows the API's reason here.
 */
export function AddToItinerary({ trip, seats }: AddToItineraryProps) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const draft = useItineraryDraft()
  const alreadyIn = draft.data?.trips.some((t) => t.tripId === trip.id) ?? false

  const add = useMutation({
    mutationFn: async () => {
      if (!draft.data) {
        await startItinerary(seats)
      }
      return addItineraryTrip(trip.id)
    },
    onSuccess: (itinerary) => {
      queryClient.setQueryData(itineraryKeys.draft, itinerary)
      void navigate({ to: '/tourist/itinerary' })
    },
    // A draft may have been started even if the trip was refused
    onError: () => queryClient.invalidateQueries({ queryKey: itineraryKeys.draft }),
  })

  if (alreadyIn) {
    return (
      <Box>
        <p className="text-sm text-gray-700">This trip is in your itinerary.</p>
        <Link to="/tourist/itinerary" className={SECONDARY_BUTTON}>
          See my itinerary
        </Link>
      </Box>
    )
  }

  return (
    <Box>
      <p className="font-semibold text-brand-navy">Planning several trips?</p>
      <p className="mt-1 text-sm text-gray-600">
        {draft.data
          ? `Add it to your itinerary, for ${seatsLabel(draft.data.seats)}.`
          : `Start an itinerary with this trip, for ${seatsLabel(seats)}.`}
      </p>
      <button
        type="button"
        onClick={() => add.mutate()}
        disabled={add.isPending || draft.isPending}
        className={`${SECONDARY_BUTTON} disabled:cursor-wait disabled:opacity-60`}
      >
        {add.isPending ? 'Saving…' : 'Add to my itinerary'}
      </button>
      {add.error && (
        <p role="alert" className="mt-3 border border-red-300 bg-red-50 px-3 py-2 text-sm text-red-800">
          {apiErrorMessage(add.error, add.error.message)}
        </p>
      )}
    </Box>
  )
}

const SECONDARY_BUTTON =
  'clip-corners mt-4 block w-full border-2 border-brand-navy px-5 py-2.5 text-center font-semibold text-brand-navy hover:bg-brand-navy hover:text-white'

function Box({ children }: { children: React.ReactNode }) {
  return <div className="mt-6 border border-gray-200 bg-white p-6 shadow-sm">{children}</div>
}
