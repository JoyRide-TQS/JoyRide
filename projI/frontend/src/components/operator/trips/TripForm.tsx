import { useRef, useState, type ChangeEvent, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { ApiError } from '../../../services/ApiError'
import { companyTripKeys, createCompanyTrip, updateCompanyTrip } from '../../../services/companyTrips'
import type { CompanyTrip, Hub, TripInput } from '../../../types/operator'
import { fromLisbonLocal, toLisbonLocal } from '../../../utils/lisbonTime'
import { formatDuration } from '../../../utils/tripFormat'
import { useGeocoding } from '../useGeocoding'
import { errorMessage, primaryButton, secondaryButton } from '../../shared/ui'
import { RouteMap } from './RouteMap'
import { RouteStopList, type EditableStop } from './RouteStopList'

type TextField = 'title' | 'hubId' | 'start' | 'end' | 'capacity' | 'pricePerSeat'

/** The form's values as typed; start and end are datetime-local values in Lisbon time. */
type Values = Record<TextField, string>

const EMPTY: Values = { title: '', hubId: '', start: '', end: '', capacity: '', pricePerSeat: '' }

const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none'
const labelClass = 'block text-sm font-medium text-gray-700'

/** The API's name of each field, for its error messages. */
const API_FIELDS: Record<TextField, keyof TripInput> = {
  title: 'title',
  hubId: 'hubId',
  start: 'scheduledStart',
  end: 'scheduledEnd',
  capacity: 'capacity',
  pricePerSeat: 'pricePerSeat',
}

/** The form's values of a trip to edit; its times as Lisbon wall-clock times. */
function toValues(trip: CompanyTrip): Values {
  return {
    title: trip.title,
    hubId: trip.hubId,
    start: toLisbonLocal(new Date(trip.scheduledStart)),
    end: toLisbonLocal(new Date(trip.scheduledEnd)),
    capacity: String(trip.capacity),
    pricePerSeat: trip.pricePerSeat.toFixed(2),
  }
}

function toInput(values: Values, stops: EditableStop[]): TripInput {
  return {
    title: values.title.trim(),
    hubId: values.hubId,
    route: stops.map(({ name, latitude, longitude }) => ({ name: name.trim(), latitude, longitude })),
    // The inputs are required, so they are complete when the form is sent; the API checks them again
    scheduledStart: fromLisbonLocal(values.start)?.toISOString() ?? '',
    scheduledEnd: fromLisbonLocal(values.end)?.toISOString() ?? '',
    capacity: Number(values.capacity),
    pricePerSeat: Number(values.pricePerSeat),
  }
}

interface TripFormProps {
  /** The company's hubs, to choose where the trip leaves from */
  hubs: Hub[]
  /** The trip to change (SCRUM-55); without it the form creates a new trip */
  trip?: CompanyTrip
  onCancel: () => void
  onSaved: (trip: CompanyTrip) => void
}

/**
 * Creates a pre-planned trip of the operator's company (SCRUM-54), or changes a scheduled one (SCRUM-55): its title,
 * departure hub, route (stops placed on the map, the hub first), schedule in Portuguese time with its duration, seats
 * and price per seat. A new trip starts SCHEDULED, and tourists only see it once it has a vehicle and a driver; a new
 * schedule notifies the tourists who booked. The API checks everything: its answer is shown next to the field it is
 * about (400), or above the buttons (an invalid schedule, seats below those booked, a vehicle or driver busy at the
 * new time: 422; a hub of another company: 403).
 */
export function TripForm({ hubs, trip, onCancel, onSaved }: TripFormProps) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(() => (trip ? toValues(trip) : EMPTY))
  const [stops, setStops] = useState<EditableStop[]>(() =>
    (trip?.route ?? []).map((stop, index) => ({ ...stop, key: index + 1 })),
  )
  const nextKey = useRef((trip?.route.length ?? 0) + 1)
  // The trip's values when the form opened, to tell whether its schedule changed
  const [original] = useState(() => (trip ? toValues(trip) : null))
  // The stop whose name is being looked up from the map, filled in if the operator hasn't typed one
  const namingStop = useRef<number | null>(null)
  const geocoding = useGeocoding({
    onAddress: (address) => {
      const key = namingStop.current
      setStops((current) =>
        current.map((stop) => (stop.key === key && stop.name.trim() === '' ? { ...stop, name: address } : stop)),
      )
    },
    onPlace: () => undefined,
  })

  const save = useMutation({
    mutationFn: (input: TripInput) => (trip ? updateCompanyTrip(trip.id, input) : createCompanyTrip(input)),
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: companyTripKeys.all })
      onSaved(saved)
    },
  })

  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {}
  const formError = save.isError && Object.keys(fieldErrors).length === 0 ? save.error : null
  const hub = hubs.find((candidate) => candidate.id === values.hubId)
  const start = fromLisbonLocal(values.start)
  const end = fromLisbonLocal(values.end)
  const minutes = start && end ? Math.round((end.getTime() - start.getTime()) / 60_000) : null
  const now = toLisbonLocal(new Date())
  // An edited trip may keep a start that has passed (it hasn't started); only a new schedule must be in the future
  const rescheduled = original === null || values.start !== original.start || values.end !== original.end
  const minStart = rescheduled ? now : undefined

  function set(field: TextField, value: string) {
    setValues((current) => ({ ...current, [field]: value }))
  }

  function newStop(name: string, latitude: number, longitude: number): EditableStop {
    return { key: nextKey.current++, name, latitude, longitude }
  }

  /** The departure point is the hub, unless the operator already placed stops. */
  function chooseHub(hubId: string) {
    set('hubId', hubId)
    const chosen = hubs.find((candidate) => candidate.id === hubId)
    if (chosen && stops.length === 0) {
      setStops([newStop(chosen.name, chosen.latitude, chosen.longitude)])
    }
  }

  function addStop(latitude: number, longitude: number) {
    const stop = newStop('', latitude, longitude)
    setStops((current) => [...current, stop])
    namingStop.current = stop.key
    geocoding.findAddress(latitude, longitude)
  }

  function moveStop(index: number, latitude: number, longitude: number) {
    setStops((current) => current.map((stop, i) => (i === index ? { ...stop, latitude, longitude } : stop)))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate(toInput(values, stops))
  }

  function fieldProps(field: TextField) {
    const error = fieldErrors[API_FIELDS[field]]
    return {
      id: `trip-${field}`,
      name: field,
      value: values[field],
      onChange: (event: ChangeEvent<HTMLInputElement>) => set(field, event.target.value),
      'aria-invalid': error ? true : undefined,
      'aria-describedby': error ? `trip-${field}-error` : undefined,
      className: `${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`,
    }
  }

  if (hubs.length === 0) {
    return (
      <div className="space-y-5">
        <p className="text-gray-600">
          A trip leaves from one of your company's hubs, and you have none yet.{' '}
          <Link to="/operator/hubs" className="font-medium text-brand-navy underline underline-offset-2">
            Register a hub
          </Link>{' '}
          first.
        </p>
        <div className="flex justify-end border-t border-gray-100 pt-5">
          <button type="button" onClick={onCancel} className={secondaryButton}>
            Close
          </button>
        </div>
      </div>
    )
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="trip-title" className={labelClass}>
            Title
          </label>
          <input {...fieldProps('title')} required maxLength={255} placeholder="Ria at sunset" />
          <FieldError id="trip-title-error" message={fieldErrors.title} />
        </div>
        <div>
          <label htmlFor="trip-hubId" className={labelClass}>
            Departure hub
          </label>
          <select
            {...fieldProps('hubId')}
            onChange={(event) => chooseHub(event.target.value)}
            required
          >
            <option value="" disabled>
              Choose a hub
            </option>
            {hubs.map((candidate) => (
              <option key={candidate.id} value={candidate.id}>
                {candidate.name}
              </option>
            ))}
          </select>
          <FieldError id="trip-hubId-error" message={fieldErrors.hubId} />
        </div>
      </div>

      <fieldset>
        <legend className={labelClass}>Route</legend>
        <p className="mt-1 text-sm text-gray-500">
          Click the map to add stops and drag them to adjust. The first stop is the departure point and the last the
          arrival point: a route needs both.
        </p>
        <div className="mt-2">
          <RouteMap stops={stops} hub={hub} onAdd={addStop} onMove={moveStop} />
        </div>
        <RouteStopList stops={stops} errors={fieldErrors} onChange={setStops} />
        <FieldError id="trip-route-error" message={fieldErrors.route} />
      </fieldset>

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="trip-start" className={labelClass}>
            Starts
          </label>
          <input {...fieldProps('start')} type="datetime-local" required min={minStart} />
          <FieldError id="trip-start-error" message={fieldErrors.scheduledStart} />
        </div>
        <div>
          <label htmlFor="trip-end" className={labelClass}>
            Ends
          </label>
          <input {...fieldProps('end')} type="datetime-local" required min={values.start || minStart} />
          <FieldError id="trip-end-error" message={fieldErrors.scheduledEnd} />
        </div>
      </div>
      <p className="text-sm text-gray-500" aria-live="polite">
        Times are in Portuguese time.
        {minutes !== null && minutes > 0 && (
          <>
            {' '}
            Duration: <span className="font-semibold text-brand-navy">{formatDuration(minutes)}</span>.
          </>
        )}
        {minutes !== null && minutes <= 0 && (
          <span className="text-red-700"> The trip must end after it starts.</span>
        )}
      </p>

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="trip-capacity" className={labelClass}>
            Seats
          </label>
          <input {...fieldProps('capacity')} type="number" required min={1} step={1} placeholder="20" />
          <FieldError id="trip-capacity-error" message={fieldErrors.capacity} />
        </div>
        <div>
          <label htmlFor="trip-pricePerSeat" className={labelClass}>
            Price per seat (€)
          </label>
          <input {...fieldProps('pricePerSeat')} type="number" required min={0.01} step={0.01} placeholder="15.00" />
          <FieldError id="trip-pricePerSeat-error" message={fieldErrors.pricePerSeat} />
        </div>
      </div>

      {trip ? (
        <p className="text-sm text-gray-500">
          Bookings keep the price they were made at, and the seats can't go below those already booked.
          {rescheduled && (
            <span className="font-medium text-brand-navy">
              {' '}
              The tourists who booked will be told about the new schedule, and may cancel with a full refund.
            </span>
          )}
        </p>
      ) : (
        <p className="text-sm text-gray-500">
          The trip is scheduled once created. Tourists only see it once it has a vehicle and a driver.
        </p>
      )}

      {formError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(formError, 'Could not save the trip. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={save.isPending} className={primaryButton}>
          {save.isPending ? 'Saving…' : trip ? 'Save changes' : 'Create trip'}
        </button>
      </div>
    </form>
  )
}

function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null
  return (
    <p id={id} className="mt-1 text-sm text-red-700">
      {message}
    </p>
  )
}
