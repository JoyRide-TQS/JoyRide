import { useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import {
  companyTripKeys,
  correctCompanyTripTimes,
  endCompanyTrip,
  startCompanyTrip,
} from '../../../services/companyTrips'
import type { CompanyTrip, TripTimesInput } from '../../../types/operator'
import { fromLisbonLocal, toLisbonLocal } from '../../../utils/lisbonTime'
import { Dialog } from '../../shared/Dialog'
import { errorMessage, primaryButton, secondaryButton } from '../../shared/ui'

/** What the dialog does: start the trip, end it, or correct its recorded times (SCRUM-57). */
export type TripTimesAction = 'start' | 'end' | 'correct'

const inputClass =
  'mt-1 block w-full border border-gray-300 bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 ' +
  'focus:ring-brand-navy/20 focus:outline-none'
const labelClass = 'block text-sm font-medium text-gray-700'

const TITLES: Record<TripTimesAction, string> = {
  start: 'Start',
  end: 'End',
  correct: 'Correct the times of',
}

interface TripTimesDialogProps {
  trip: CompanyTrip
  action: TripTimesAction | null
  onClose: () => void
  onDone: (trip: CompanyTrip, action: TripTimesAction) => void
}

/**
 * Starting, ending or correcting the times of a trip by hand (SCRUM-57), when the recorded times don't match reality.
 * Times are typed in Portuguese time and can't be in the future (AC5); the start can't be before the scheduled start
 * and the end must come after the start. A trip in progress only has its start corrected (AC3); a completed one its
 * start, end or both (AC4). The backend checks every rule again and its message is shown when it refuses.
 */
export function TripTimesDialog({ trip, action, onClose, onDone }: TripTimesDialogProps) {
  return (
    <Dialog open={action !== null} title={action ? `${TITLES[action]} ${trip.title}` : ''} onClose={onClose}>
      {action && <TripTimesForm key={action} trip={trip} action={action} onClose={onClose} onDone={onDone} />}
    </Dialog>
  )
}

interface FormProps {
  trip: CompanyTrip
  action: TripTimesAction
  onClose: () => void
  onDone: (trip: CompanyTrip, action: TripTimesAction) => void
}

function localOrEmpty(instant: string | null): string {
  return instant ? toLisbonLocal(new Date(instant)) : ''
}

function TripTimesForm({ trip, action, onClose, onDone }: FormProps) {
  const queryClient = useQueryClient()
  const now = toLisbonLocal(new Date())
  const originalStart = localOrEmpty(trip.actualStart)
  const originalEnd = localOrEmpty(trip.actualEnd)
  const [start, setStart] = useState(action === 'start' ? now : originalStart)
  const [end, setEnd] = useState(action === 'end' ? now : originalEnd)

  const showsStart = action !== 'end'
  const showsEnd = action === 'end' || (action === 'correct' && trip.state === 'COMPLETED')
  const scheduledStart = toLisbonLocal(new Date(trip.scheduledStart))

  const save = useMutation({
    mutationFn: () => {
      if (action === 'start') return startCompanyTrip(trip.id, isoOf(start))
      if (action === 'end') return endCompanyTrip(trip.id, isoOf(end))
      return correctCompanyTripTimes(trip.id, changes())
    },
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: companyTripKeys.all })
      onDone(saved, action)
    },
  })

  /** Only the times the operator changed: what is left out stays as it was. */
  function changes(): TripTimesInput {
    const input: TripTimesInput = {}
    if (start !== originalStart) input.actualStart = isoOf(start)
    if (showsEnd && end !== originalEnd) input.actualEnd = isoOf(end)
    return input
  }

  const problem = clientProblem()

  /** The same rules as the backend, so the operator sees what is wrong before sending. */
  function clientProblem(): string | null {
    if (showsStart && start && start > now) return 'The actual start cannot be in the future.'
    if (showsEnd && end && end > now) return 'The actual end cannot be in the future.'
    if (showsStart && start && start < scheduledStart) return 'The actual start cannot be before the scheduled start.'
    const effectiveStart = showsStart ? start : originalStart
    if (showsEnd && end && effectiveStart && end <= effectiveStart) {
      return 'The actual end must be after the actual start.'
    }
    if (action === 'correct' && start === originalStart && (!showsEnd || end === originalEnd)) {
      return 'Change the actual start or end to correct them.'
    }
    return null
  }

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (problem === null) save.mutate()
  }

  function close() {
    save.reset()
    onClose()
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <p className="text-gray-600">{intro(action, trip)}</p>

      <div className="grid gap-5 sm:grid-cols-2">
        {showsStart && (
          <div>
            <label htmlFor="trip-actual-start" className={labelClass}>
              Actual start
            </label>
            <input
              id="trip-actual-start"
              type="datetime-local"
              className={inputClass}
              value={start}
              min={scheduledStart}
              max={now}
              required
              onChange={(event) => setStart(event.target.value)}
            />
          </div>
        )}
        {showsEnd && (
          <div>
            <label htmlFor="trip-actual-end" className={labelClass}>
              Actual end
            </label>
            <input
              id="trip-actual-end"
              type="datetime-local"
              className={inputClass}
              value={end}
              min={(showsStart ? start : originalStart) || undefined}
              max={now}
              required
              onChange={(event) => setEnd(event.target.value)}
            />
          </div>
        )}
      </div>
      <p className="text-sm text-gray-500" aria-live="polite">
        Times are in Portuguese time.
        {problem && <span className="text-red-700"> {problem}</span>}
      </p>

      {save.isError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(save.error, 'Could not save the times. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3">
        <button type="button" className={secondaryButton} onClick={close}>
          Back
        </button>
        <button type="submit" className={primaryButton} disabled={save.isPending || problem !== null}>
          {submitLabel(action, save.isPending)}
        </button>
      </div>
    </form>
  )
}

function isoOf(local: string): string {
  return fromLisbonLocal(local)?.toISOString() ?? ''
}

function intro(action: TripTimesAction, trip: CompanyTrip): string {
  if (action === 'start') {
    return `When did the trip start? Its vehicle ${trip.vehicleCode ?? ''} will be in use until it ends, and bookings still unpaid expire.`
  }
  if (action === 'end') {
    return 'When did the trip end? Its vehicle and driver become free for other trips.'
  }
  return trip.state === 'IN_PROGRESS'
    ? 'Correct when the trip started; it stays in progress. The tourists who booked it are notified.'
    : 'Correct when the trip started, ended or both, up to 24 hours after it ended. The tourists who booked it are notified.'
}

function submitLabel(action: TripTimesAction, pending: boolean): string {
  if (action === 'start') return pending ? 'Starting…' : 'Start trip'
  if (action === 'end') return pending ? 'Ending…' : 'End trip'
  return pending ? 'Saving…' : 'Save times'
}
