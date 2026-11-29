import { Link } from '@tanstack/react-router'
import { useItineraryDraft } from '../../../hooks/useItineraryDraft'

/** "Make your itinerary", on the right of the search's title, with the number of trips already in it. */
export function ItineraryLink() {
  const draft = useItineraryDraft()
  const trips = draft.data?.trips.length ?? 0

  return (
    <Link
      to="/tourist/itinerary"
      className="clip-corners inline-flex items-center gap-2 border-2 border-brand-navy px-5 py-2.5 font-semibold text-brand-navy hover:bg-brand-navy hover:text-white"
    >
      Make your itinerary
      {trips > 0 && (
        <span
          aria-label={`${trips} ${trips === 1 ? 'trip' : 'trips'} in it`}
          className="bg-brand-orange px-2 py-0.5 text-xs font-bold text-brand-navy"
        >
          {trips}
        </span>
      )}
    </Link>
  )
}
