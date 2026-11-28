import { useState, type ChangeEvent, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { createHub, hubKeys, updateHub } from '../../services/hubs'
import type { Hub, HubInput } from '../../types/operator'
import { HubLocationMap } from './HubLocationMap'
import { AddressSuggestion } from './AddressSuggestion'
import { useHubLocation } from './useHubLocation'
import { errorAttributes, formErrors, labelClass } from '../shared/form'
import { FieldError, FormActions, FormError } from '../shared/FormParts'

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
  const hubLocation = useHubLocation({
    address: values.address,
    onAddress: (address) => set('address', address),
    onCoordinates: (latitude, longitude) => setValues((current) => ({ ...current, latitude, longitude })),
  })

  const save = useMutation({
    mutationFn: (input: HubInput) => (hub ? updateHub(hub.id, input) : createHub(input)),
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: hubKeys.all })
      onSaved(saved)
    },
  })

  const { fieldErrors, formError } = formErrors(save, 'Could not save the hub. Check your connection and try again.')
  const closesAfterMidnight = values.closingHours !== '' && values.closingHours < values.openingHours

  function set(field: Field, value: string) {
    setValues((current) => ({ ...current, [field]: value }))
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
      ...errorAttributes(`hub-${field}`, error),
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div>
        <label htmlFor="hub-name" className={labelClass}>
          Name
        </label>
        <input {...fieldProps('name')} required maxLength={255} placeholder="Hub Ria" />
        <FieldError id="hub-name" message={fieldErrors.name} />
      </div>

      <div>
        <label htmlFor="hub-address" className={labelClass}>
          Address
        </label>
        <input
          {...fieldProps('address')}
          onBlur={hubLocation.locateAddress}
          required
          maxLength={255}
          placeholder="Canal Central, Aveiro"
        />
        <FieldError id="hub-address" message={fieldErrors.address} />
        <AddressSuggestion state={hubLocation.state} address={values.address} onUse={hubLocation.applyAddress} />
      </div>

      <HubLocationMap
        latitude={coordinate(values.latitude)}
        longitude={coordinate(values.longitude)}
        focus={hubLocation.mapFocus}
        onPick={hubLocation.pickLocation}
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
          <FieldError id="hub-latitude" message={fieldErrors.latitude} />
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
          <FieldError id="hub-longitude" message={fieldErrors.longitude} />
        </div>
      </div>

      <div className="grid gap-5 sm:grid-cols-3">
        <div>
          <label htmlFor="hub-maxVehicles" className={labelClass}>
            Maximum vehicles
          </label>
          <input {...fieldProps('maxVehicles')} type="number" required min={1} step={1} placeholder="10" />
          <FieldError id="hub-maxVehicles" message={fieldErrors.maxVehicles} />
        </div>
        <div>
          <label htmlFor="hub-openingHours" className={labelClass}>
            Opens at
          </label>
          <input {...fieldProps('openingHours')} type="time" required />
          <FieldError id="hub-openingHours" message={fieldErrors.openingHours} />
        </div>
        <div>
          <label htmlFor="hub-closingHours" className={labelClass}>
            Closes at
          </label>
          <input {...fieldProps('closingHours')} type="time" required />
          <FieldError id="hub-closingHours" message={fieldErrors.closingHours} />
        </div>
      </div>
      <p className="text-sm text-gray-500">
        Times are in Portuguese time.
        {closesAfterMidnight && ' The closing time is earlier than the opening time, so the hub closes after midnight.'}
      </p>

      <FormError message={formError} />

      <FormActions submitLabel={hub ? 'Save changes' : 'Register hub'} pending={save.isPending} onCancel={onCancel} />
    </form>
  )
}

/** A typed coordinate as a number, or null while it is empty or not a number yet. */
function coordinate(value: string): number | null {
  if (value.trim() === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}
