import type { TripDetails } from '../../../types/trip'
import { seatLimitMessage } from '../../../utils/booking'
import { MinusIcon, PlusIcon } from '../../shared/icons'

const STEP_CLASS =
  'flex h-11 w-11 items-center justify-center border border-gray-300 text-brand-navy hover:bg-gray-100 disabled:cursor-wait disabled:opacity-40 aria-disabled:cursor-not-allowed aria-disabled:opacity-40'

interface SeatPickerProps {
  trip: TripDetails
  seats: number
  /** Most seats this tourist can book now (see maxBookableSeats) */
  maxSeats: number
  onChange: (seats: number) => void
  /** Called with the reason when the + button reaches the limit, or is pressed at it */
  onLimitReached: (message: string) => void
  disabled: boolean
}

/** − and + buttons, from 1 up to the seats this tourist can book (BR11, BR33). */
export function SeatPicker({ trip, seats, maxSeats, onChange, onLimitReached, disabled }: SeatPickerProps) {
  const atLimit = seats >= maxSeats

  function addSeat() {
    if (atLimit) {
      onLimitReached(seatLimitMessage(trip))
      return
    }
    onChange(seats + 1)
    if (seats + 1 === maxSeats) {
      onLimitReached(seatLimitMessage(trip))
    }
  }

  return (
    <div className="mt-6">
      <p id="seats-label" className="text-xs font-semibold tracking-widest text-gray-500 uppercase">
        Seats
      </p>
      <div role="group" aria-labelledby="seats-label" className="mt-2 flex items-center gap-4">
        <button
          type="button"
          aria-label="One seat fewer"
          onClick={() => onChange(seats - 1)}
          disabled={disabled || seats <= 1}
          className={STEP_CLASS}
        >
          <MinusIcon />
        </button>
        <output aria-live="polite" className="min-w-8 text-center text-2xl font-semibold text-brand-navy">
          {seats}
        </output>
        {/* Not disabled at the limit, so pressing it explains the limit; aria-disabled tells screen readers */}
        <button
          type="button"
          aria-label="One seat more"
          aria-disabled={atLimit || undefined}
          onClick={addSeat}
          disabled={disabled}
          className={STEP_CLASS}
        >
          <PlusIcon />
        </button>
      </div>
    </div>
  )
}
