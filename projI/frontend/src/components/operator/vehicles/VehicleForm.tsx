import { useState, type ChangeEvent, type FormEvent, type SelectHTMLAttributes } from 'react'
import { useMutation, useQueryClient, type UseQueryResult } from '@tanstack/react-query'
import { useVehicleOptions } from '../../../hooks/useVehicleOptions'
import { ApiError } from '../../../services/ApiError'
import { registerVehicle, updateVehicle, vehicleKeys } from '../../../services/vehicles'
import type { Hub, Vehicle, VehicleInput, VehicleOption } from '../../../types/operator'
import { LOCKED_STATES, STATE_LABELS } from '../../../utils/vehicleStates'
import { errorMessage, primaryButton, secondaryButton } from '../ui'

type Field = keyof VehicleInput

/** The form's values as typed; the seats are converted when it is sent. */
type Values = Record<Field, string>

const EMPTY: Values = {
  code: '',
  type: '',
  energyType: '',
  licenceCategory: '',
  seatCapacity: '',
  hubId: '',
  description: '',
}

const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none disabled:cursor-not-allowed disabled:bg-gray-50 disabled:text-gray-500'
const labelClass = 'block text-sm font-medium text-gray-700'

function toValues(vehicle: Vehicle): Values {
  return {
    code: vehicle.code,
    type: vehicle.type ?? '',
    energyType: vehicle.energyType ?? '',
    licenceCategory: vehicle.licenceCategory ?? '',
    seatCapacity: vehicle.seatCapacity === null ? '' : String(vehicle.seatCapacity),
    hubId: vehicle.hubId ?? '',
    description: vehicle.description ?? '',
  }
}

/** The selects only offer the values the backend listed, so the casts hold; the backend checks them again. */
function toInput(values: Values): VehicleInput {
  return {
    code: values.code.trim(),
    type: values.type,
    energyType: values.energyType as VehicleInput['energyType'],
    licenceCategory: values.licenceCategory as VehicleInput['licenceCategory'],
    seatCapacity: Number(values.seatCapacity),
    hubId: values.hubId,
    description: values.description.trim() || null,
  }
}

interface VehicleFormProps {
  /** The company's hubs, to choose where the vehicle is kept */
  hubs: Hub[]
  /** How many vehicles each hub stores (hub id to count), when the fleet is loaded */
  vehicleCounts?: Map<string, number>
  /** The vehicle to edit; without it the form registers a new vehicle */
  vehicle?: Vehicle
  onCancel: () => void
  onSaved: (vehicle: Vehicle) => void
}

/**
 * Registers or edits a vehicle of the operator's company (SCRUM-52). A new vehicle starts inactive. The code and the
 * type can't be changed after registering. A reserved or in-use vehicle keeps its hub, energy type and licence
 * category, so those fields are locked. Full hubs can't be chosen. The choices of type, energy type and licence
 * category come from the backend. The API checks everything: its answer is shown next to the
 * field it is about (400), or above the buttons for a code already in use (409) or a broken rule (422: a full hub,
 * a scheduled trip the vehicle no longer fits, a driver without the licence).
 */
export function VehicleForm({ hubs, vehicleCounts, vehicle, onCancel, onSaved }: VehicleFormProps) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(vehicle ? toValues(vehicle) : EMPTY)
  const locked = vehicle !== undefined && LOCKED_STATES.includes(vehicle.state)
  const options = useVehicleOptions()

  const save = useMutation({
    mutationFn: (input: VehicleInput) => {
      if (!vehicle) return registerVehicle(input)
      // The code and the type are not editable, so they are not sent
      const { energyType, licenceCategory, seatCapacity, hubId, description } = input
      return updateVehicle(vehicle.id, { energyType, licenceCategory, seatCapacity, hubId, description })
    },
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: vehicleKeys.all })
      onSaved(saved)
    },
  })

  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {}
  const formError = save.isError && Object.keys(fieldErrors).length === 0 ? save.error : null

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
      id: `vehicle-${field}`,
      name: field,
      value: values[field],
      onChange: (event: ChangeEvent<HTMLInputElement | HTMLSelectElement>) => set(field, event.target.value),
      'aria-invalid': error ? true : undefined,
      'aria-describedby': error ? `vehicle-${field}-error` : undefined,
      className: `${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`,
    }
  }

  /** "Aveiro Hub · 3 of 10 vehicles", or "full"; the vehicle's own hub always has room for it. */
  function hubOption(hub: Hub) {
    const count = vehicleCounts?.get(hub.id)
    const ownHub = vehicle?.hubId === hub.id
    const full = count !== undefined && count >= hub.maxVehicles && !ownHub
    const usage = count === undefined ? `up to ${hub.maxVehicles} vehicles` : `${count} of ${hub.maxVehicles} vehicles`
    return (
      <option key={hub.id} value={hub.id} disabled={full}>
        {hub.name} · {full ? 'full' : usage}
      </option>
    )
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      {locked && (
        <p className="border border-brand-yellow bg-brand-yellow/15 px-4 py-3 text-sm text-brand-navy">
          This vehicle is {STATE_LABELS[vehicle.state].toLowerCase()}, so its hub, energy type and licence category
          can't be changed until it is free again.
        </p>
      )}

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="vehicle-code" className={labelClass}>
            Code
          </label>
          <input
            {...fieldProps('code')}
            required
            maxLength={255}
            placeholder="RT-MOL-03"
            disabled={vehicle !== undefined}
            aria-describedby={vehicle ? 'vehicle-code-hint' : fieldProps('code')['aria-describedby']}
          />
          {vehicle ? (
            <p id="vehicle-code-hint" className="mt-1 text-sm text-gray-500">
              The code can't be changed.
            </p>
          ) : (
            <FieldError field="code" message={fieldErrors.code} />
          )}
        </div>
        <div>
          <label htmlFor="vehicle-type" className={labelClass}>
            Type
          </label>
          <OptionSelect
            {...fieldProps('type')}
            options={options.types}
            placeholder="Choose a type"
            disabled={vehicle !== undefined}
            aria-describedby={vehicle ? 'vehicle-type-hint' : fieldProps('type')['aria-describedby']}
          />
          {vehicle ? (
            <p id="vehicle-type-hint" className="mt-1 text-sm text-gray-500">
              The type can't be changed.
            </p>
          ) : (
            <FieldError field="type" message={fieldErrors.type} />
          )}
        </div>
      </div>

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="vehicle-energyType" className={labelClass}>
            Energy type
          </label>
          <OptionSelect
            {...fieldProps('energyType')}
            options={options.energyTypes}
            placeholder="Choose an energy type"
            disabled={locked}
          />
          <FieldError field="energyType" message={fieldErrors.energyType} />
        </div>
        <div>
          <label htmlFor="vehicle-licenceCategory" className={labelClass}>
            Required licence
          </label>
          <OptionSelect
            {...fieldProps('licenceCategory')}
            options={options.licenceCategories}
            placeholder="Choose a licence category"
            disabled={locked}
          />
          <FieldError field="licenceCategory" message={fieldErrors.licenceCategory} />
        </div>
      </div>

      <div className="grid gap-5 sm:grid-cols-3">
        <div>
          <label htmlFor="vehicle-seatCapacity" className={labelClass}>
            Seats
          </label>
          <input {...fieldProps('seatCapacity')} type="number" required min={1} step={1} placeholder="20" />
          <FieldError field="seatCapacity" message={fieldErrors.seatCapacity} />
        </div>
        <div className="sm:col-span-2">
          <label htmlFor="vehicle-hubId" className={labelClass}>
            Hub
          </label>
          <select {...fieldProps('hubId')} required disabled={locked}>
            <option value="" disabled>
              Choose a hub
            </option>
            {hubs.map(hubOption)}
          </select>
          <FieldError field="hubId" message={fieldErrors.hubId} />
        </div>
      </div>

      <div>
        <label htmlFor="vehicle-description" className={labelClass}>
          Description <span className="font-normal text-gray-500">(optional)</span>
        </label>
        <input {...fieldProps('description')} maxLength={255} placeholder="Blue moliceiro with a painted bow" />
        <FieldError field="description" message={fieldErrors.description} />
      </div>

      {!vehicle && <p className="text-sm text-gray-500">New vehicles start inactive: activate them when they're ready.</p>}

      {formError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(formError, 'Could not save the vehicle. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={save.isPending} className={primaryButton}>
          {save.isPending ? 'Saving…' : vehicle ? 'Save changes' : 'Register vehicle'}
        </button>
      </div>
    </form>
  )
}

interface OptionSelectProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, 'value'> {
  value: string
  options: UseQueryResult<VehicleOption[]>
  placeholder: string
}

/**
 * A required select of a list the backend gives (types, energy types, licence categories). While the list loads, or
 * if it can't be loaded, the select says so and can't be used; the vehicle's own value always stays shown.
 */
function OptionSelect({ options, placeholder, disabled, ...props }: OptionSelectProps) {
  const choices = options.data ?? []
  const status = options.isPending ? 'Loading…' : options.isError ? 'Could not load the choices' : placeholder
  return (
    <select {...props} required disabled={disabled || !options.data}>
      <option value="" disabled>
        {status}
      </option>
      {choices.map((option) => (
        <option key={option.value} value={option.value}>
          {option.label}
        </option>
      ))}
      {props.value && !choices.some((option) => option.value === props.value) && (
        <option value={props.value}>{props.value}</option>
      )}
    </select>
  )
}

function FieldError({ field, message }: { field: Field; message?: string }) {
  if (!message) return null
  return (
    <p id={`vehicle-${field}-error`} className="mt-1 text-sm text-red-700">
      {message}
    </p>
  )
}
