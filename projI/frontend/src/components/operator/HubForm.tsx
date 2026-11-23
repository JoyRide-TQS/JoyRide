import { useState, type ChangeEvent, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../../services/ApiError'
import { createHub, hubKeys, updateHub } from '../../services/hubs'
import type { Hub, HubInput } from '../../types/operator'
import { HubLocationMap } from './HubLocationMap'
import { errorMessage, primaryButton, secondaryButton } from './ui'

type Field = keyof HubInput

/** The form's values as typed; numbers are converted when it is sent. */
type Values = Record<Field, string>

const EMPTY: Values = {
  name: '',
  address: '',
  latitude: '',
  longitude: '',
  maxVehicles: '',
  openingHours: '09:00',
  closingHours: '19:00',
}

const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none'
const labelClass = 'block text-sm font-medium text-gray-700'

function toValues(hub: Hub): Values {
  return {
    name: hub.name,
    address: hub.address,
    latitude: String(hub.latitude),
    longitude: String(hub.longitude),
    maxVehicles: String(hub.maxVehicles),
    openingHours: hub.openingHours,
    closingHours: hub.closingHours,
  }
}

function toInput(values: Values): HubInput {
  return {
    name: values.name.trim(),
    address: values.address.trim(),
    latitude: Number(values.latitude),
    longitude: Number(values.longitude),
    maxVehicles: Number(values.maxVehicles),
    openingHours: values.openingHours,
    closingHours: values.closingHours,
  }
}

interface HubFormProps {
  /** The hub to edit; without it the form registers a new hub */
  hub?: Hub
  onCancel: () => void
  onSaved: (hub: Hub) => void
}

/**
 * Registers or edits a hub of the operator's company (SCRUM-50). The browser checks the obvious mistakes; the API
 * checks everything and its answer is shown next to the field it is about (400), or above the buttons for a
 * duplicate name (409) or a broken business rule (422, e.g. BR4 or BR31).
 */
export function HubForm({ hub, onCancel, onSaved }: HubFormProps) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(hub ? toValues(hub) : EMPTY)

  const save = useMutation({
    mutationFn: (input: HubInput) => (hub ? updateHub(hub.id, input) : createHub(input)),
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: hubKeys.all })
      onSaved(saved)
    },
  })

  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {}
  const formError = save.isError && Object.keys(fieldErrors).length === 0 ? save.error : null
  const closesAfterMidnight = values.closingHours !== '' && values.closingHours < values.openingHours

  function set(field: Field, value: string) {
    setValues((current) => ({ ...current, [field]: value }))
  }

  function pickLocation(latitude: number, longitude: number) {
    setValues((current) => ({ ...current, latitude: latitude.toFixed(6), longitude: longitude.toFixed(6) }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    save.mutate(toInput(values))
  }

  function fieldProps(field: Field) {
    const error = fieldErrors[field]
    return {
      id: `hub-${field}`,
      name: field,
      value: values[field],
      onChange: (event: ChangeEvent<HTMLInputElement>) => set(field, event.target.value),
      'aria-invalid': error ? true : undefined,
      'aria-describedby': error ? `hub-${field}-error` : undefined,
      className: `${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`,
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div>
        <label htmlFor="hub-name" className={labelClass}>
          Name
        </label>
        <input {...fieldProps('name')} required maxLength={255} placeholder="Hub Ria" />
        <FieldError field="name" message={fieldErrors.name} />
      </div>

      <div>
        <label htmlFor="hub-address" className={labelClass}>
          Address
        </label>
        <input {...fieldProps('address')} required maxLength={255} placeholder="Canal Central, Aveiro" />
        <FieldError field="address" message={fieldErrors.address} />
      </div>

      <HubLocationMap
        latitude={coordinate(values.latitude)}
        longitude={coordinate(values.longitude)}
        onPick={pickLocation}
      />

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="hub-latitude" className={labelClass}>
            Latitude
          </label>
          <input
            {...fieldProps('latitude')}
            type="number"
            required
            min={-90}
            max={90}
            step="0.000001"
            placeholder="40.641100"
          />
          <FieldError field="latitude" message={fieldErrors.latitude} />
        </div>
        <div>
          <label htmlFor="hub-longitude" className={labelClass}>
            Longitude
          </label>
          <input
            {...fieldProps('longitude')}
            type="number"
            required
            min={-180}
            max={180}
            step="0.000001"
            placeholder="-8.653600"
          />
          <FieldError field="longitude" message={fieldErrors.longitude} />
        </div>
      </div>

      <div className="grid gap-5 sm:grid-cols-3">
        <div>
          <label htmlFor="hub-maxVehicles" className={labelClass}>
            Maximum vehicles
          </label>
          <input {...fieldProps('maxVehicles')} type="number" required min={1} step={1} placeholder="10" />
          <FieldError field="maxVehicles" message={fieldErrors.maxVehicles} />
        </div>
        <div>
          <label htmlFor="hub-openingHours" className={labelClass}>
            Opens at
          </label>
          <input {...fieldProps('openingHours')} type="time" required />
          <FieldError field="openingHours" message={fieldErrors.openingHours} />
        </div>
        <div>
          <label htmlFor="hub-closingHours" className={labelClass}>
            Closes at
          </label>
          <input {...fieldProps('closingHours')} type="time" required />
          <FieldError field="closingHours" message={fieldErrors.closingHours} />
        </div>
      </div>
      <p className="text-sm text-gray-500">
        Times are in Portuguese time.
        {closesAfterMidnight && ' The closing time is earlier than the opening time, so the hub closes after midnight.'}
      </p>

      {formError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(formError, 'Could not save the hub. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={save.isPending} className={primaryButton}>
          {save.isPending ? 'Saving…' : hub ? 'Save changes' : 'Register hub'}
        </button>
      </div>
    </form>
  )
}

/** A typed coordinate as a number, or null while it is empty or not a number yet. */
function coordinate(value: string): number | null {
  if (value.trim() === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

function FieldError({ field, message }: { field: Field; message?: string }) {
  if (!message) return null
  return (
    <p id={`hub-${field}-error`} className="mt-1 text-sm text-red-700">
      {message}
    </p>
  )
}
