import { apiErrorMessage } from '../../../services/ApiError'
import type { Itinerary } from '../../../types/itinerary'
import { formatLongDay, formatPrice, seatsLabel } from '../../../utils/tripFormat'
import { CalendarIcon } from '../icons'
import { GroupSeats } from './GroupSeats'

interface ItinerarySummaryProps {
  /** The draft, or null before the tourist starts one */
  draft: Itinerary | null
  seats: number
  onSeatsChange: (seats: number) => void
  savingSeats: boolean
  onBook: () => void
  booking: boolean
  bookError: Error | null
  onDiscard: () => void
  discarding: boolean
}

/**
 * Left column of the itinerary page: the group's seats, the first and last day, the cost and the button to book every
 * trip at once (BR14). Booking is disabled while the draft is empty or a trip is no longer available (AC10).
 */
export function ItinerarySummary({
  draft,
  seats,
  onSeatsChange,
  savingSeats,
  onBook,
  booking,
  bookError,
  onDiscard,
  discarding,
}: ItinerarySummaryProps) {
  const trips = draft?.trips ?? []
  const first = trips.at(0)
  const last = trips.at(-1)
  const pricePerPerson = trips.reduce((sum, trip) => sum + trip.price, 0)
  const blocked = trips.some((trip) => trip.unavailableReason !== null)

  return (
    <div className="space-y-5">
      <GroupSeats seats={seats} onChange={onSeatsChange} pending={savingSeats} />

      <SummaryRow label="Start">{first ? formatLongDay(first.startTime) : 'Day of your first trip'}</SummaryRow>
      <SummaryRow label="End">{last ? formatLongDay(last.startTime) : 'Day of your last trip'}</SummaryRow>

      <div className="border border-gray-200 bg-white px-5 py-4">
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">Cost</p>
        <p aria-live="polite" className="mt-1 text-3xl font-bold text-brand-navy">
          {formatPrice(draft?.totalPrice ?? 0)}
        </p>
        <p className="text-sm text-gray-500">
          {seatsLabel(seats)} × {formatPrice(pricePerPerson)} per person
        </p>
      </div>

      <button
        type="button"
        onClick={onBook}
        disabled={!draft?.bookable || booking}
        className="clip-corners w-full bg-brand-navy px-6 py-3.5 text-lg font-semibold text-white hover:bg-brand-navy/85 disabled:cursor-not-allowed disabled:opacity-50"
      >
        {booking ? 'Booking…' : 'Book itinerary'}
      </button>
      <p className="text-sm text-gray-500">
        {blocked
          ? 'Substitute or remove the trips that are no longer available to book your itinerary.'
          : 'Every trip is booked, or none is. You then have 15 minutes to pay.'}
      </p>

      {bookError && (
        <div role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          <p className="font-semibold">Could not book your itinerary</p>
          <p className="mt-0.5">{apiErrorMessage(bookError, bookError.message)}</p>
        </div>
      )}

      {draft && (
        <button
          type="button"
          onClick={onDiscard}
          disabled={discarding}
          className="text-sm font-medium text-gray-600 underline underline-offset-4 hover:text-red-700 disabled:opacity-50"
        >
          Discard itinerary
        </button>
      )}
    </div>
  )
}

function SummaryRow({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-center gap-3 border border-gray-200 bg-white px-5 py-4">
      <CalendarIcon className="h-5 w-5 shrink-0 text-gray-500" />
      <div>
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">{label}</p>
        <p className="text-brand-navy">{children}</p>
      </div>
    </div>
  )
}
