import { MinusIcon, PlusIcon } from '../../shared/icons'

/** Same look as the seat picker of the trip page (booking/SeatPicker). */
const STEP_CLASS =
  'flex h-11 w-11 items-center justify-center border border-gray-300 text-brand-navy hover:bg-gray-100 disabled:cursor-not-allowed disabled:opacity-40'

interface GroupSeatsProps {
  seats: number
  onChange: (seats: number) => void
  /** A change is being saved */
  pending: boolean
}

/**
 * − and + buttons for the seats of the group, booked on every trip of the itinerary. The upper limits depend on each
 * trip (seats left, BR11; seats per person, BR33): the API checks them and its reason is shown when it says no.
 */
export function GroupSeats({ seats, onChange, pending }: GroupSeatsProps) {
  return (
    <div>
      <p id="group-seats-label" className="text-xs font-semibold tracking-widest text-gray-500 uppercase">
        Seats
      </p>
      <div role="group" aria-labelledby="group-seats-label" className="mt-2 flex items-center gap-4">
        <button
          type="button"
          aria-label="One seat fewer"
          onClick={() => onChange(seats - 1)}
          disabled={pending || seats <= 1}
          className={STEP_CLASS}
        >
          <MinusIcon />
        </button>
        <output aria-live="polite" className="min-w-8 text-center text-2xl font-semibold text-brand-navy">
          {seats}
        </output>
        <button
          type="button"
          aria-label="One seat more"
          onClick={() => onChange(seats + 1)}
          disabled={pending}
          className={STEP_CLASS}
        >
          <PlusIcon />
        </button>
      </div>
    </div>
  )
}
