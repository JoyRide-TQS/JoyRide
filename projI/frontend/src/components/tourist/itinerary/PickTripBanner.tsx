import { Link } from '@tanstack/react-router'
import { useItineraryDraft } from '../../../hooks/useItineraryDraft'
import { seatsLabel } from '../../../utils/tripFormat'

/**
 * Over the search while the tourist picks a trip for their itinerary: one to add, or one to put in place of the trip
 * `replace` (AC10; the search then starts on that trip's day, and clearing the filter shows every trip).
 */
export function PickTripBanner({ replace }: { replace?: string }) {
  const draft = useItineraryDraft()
  const replaced = replace ? draft.data?.trips.find((trip) => trip.tripId === replace) : undefined

  return (
    <div className="mt-6 flex flex-wrap items-center justify-between gap-3 border-l-4 border-brand-orange bg-brand-yellow/15 px-5 py-4">
      <p className="text-brand-navy">
        {replace ? (
          <>
            Choose a trip to put in place of <span className="font-semibold">“{replaced?.title ?? 'your trip'}”</span>
          </>
        ) : (
          'Choose a trip to add to your itinerary'
        )}
        {draft.data && `, for ${seatsLabel(draft.data.seats)}`}.
      </p>
      <Link to="/tourist/itinerary" className="text-sm font-medium text-brand-navy underline underline-offset-4">
        Back to my itinerary
      </Link>
    </div>
  )
}
