import { formatGap } from '../../../utils/itinerary'

/** Between two trips: the time the tourist has to get from one to the next (at least 15 minutes, BR13). */
export function TripGap({ minutes }: { minutes: number }) {
  return (
    <p className="flex items-center gap-3 py-1 pl-6 text-sm text-gray-500">
      <span aria-hidden="true" className="h-6 border-l-2 border-dotted border-gray-300" />
      {formatGap(minutes)} to the next trip
    </p>
  )
}
