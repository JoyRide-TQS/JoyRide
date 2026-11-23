import { useState, type ChangeEvent, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useVehicleOptions } from '../../../hooks/useVehicleOptions'
import { ApiError } from '../../../services/ApiError'
import { driverKeys, registerDriver } from '../../../services/drivers'
import type { Driver, DriverInput } from '../../../types/operator'
import { todayInLisbon } from '../../../utils/licence'
import { OptionSelect } from '../OptionSelect'
import { errorMessage, primaryButton, secondaryButton } from '../ui'

type Field = keyof DriverInput

/** The form's values as typed. */
type Values = Record<Field, string>

const EMPTY: Values = {
  firstName: '',
  lastName: '',
  licenceNumber: '',
  licenceCategory: '',
  licenceExpiry: '',
}

const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none disabled:cursor-not-allowed disabled:bg-gray-50 disabled:text-gray-500'
const labelClass = 'block text-sm font-medium text-gray-700'

/** The category select only offers the values the backend listed, so the cast holds; the backend checks it again. */
function toInput(values: Values): DriverInput {
  return {
    firstName: values.firstName.trim(),
    lastName: values.lastName.trim(),
    licenceNumber: values.licenceNumber.trim().toUpperCase(),
    licenceCategory: values.licenceCategory as DriverInput['licenceCategory'],
    licenceExpiry: values.licenceExpiry,
  }
}

interface DriverFormProps {
  onCancel: () => void
  onSaved: (driver: Driver) => void
}

/**
 * Registers a driver of the operator's company (SCRUM-53). Drivers get no account on JoyRide. The licence categories
 * come from the backend, and the date picker starts at today in Lisbon, as an expired licence is refused (BR34). The
 * API checks everything: its answer is shown next to the field it is about (400), or above the buttons for a licence
 * number the company already registered (409) or an expired licence (422).
 */
export function DriverForm({ onCancel, onSaved }: DriverFormProps) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(EMPTY)
  const { licenceCategories } = useVehicleOptions()
  const today = todayInLisbon()

  const save = useMutation({
    mutationFn: registerDriver,
    onSuccess: async (saved) => {
      await queryClient.invalidateQueries({ queryKey: driverKeys.all })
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
      id: `driver-${field}`,
      name: field,
      value: values[field],
      onChange: (event: ChangeEvent<HTMLInputElement | HTMLSelectElement>) => set(field, event.target.value),
      'aria-invalid': error ? true : undefined,
      'aria-describedby': error ? `driver-${field}-error` : undefined,
      className: `${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`,
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="driver-firstName" className={labelClass}>
            First name
          </label>
          <input {...fieldProps('firstName')} required maxLength={255} autoComplete="off" />
          <FieldError field="firstName" message={fieldErrors.firstName} />
        </div>
        <div>
          <label htmlFor="driver-lastName" className={labelClass}>
            Last name
          </label>
          <input {...fieldProps('lastName')} required maxLength={255} autoComplete="off" />
          <FieldError field="lastName" message={fieldErrors.lastName} />
        </div>
      </div>

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label htmlFor="driver-licenceNumber" className={labelClass}>
            Licence number
          </label>
          <input
            {...fieldProps('licenceNumber')}
            required
            maxLength={255}
            autoComplete="off"
            autoCapitalize="characters"
            spellCheck={false}
            placeholder="AV-123456"
            className={`${fieldProps('licenceNumber').className} uppercase placeholder:normal-case`}
          />
          <FieldError field="licenceNumber" message={fieldErrors.licenceNumber} />
        </div>
        <div>
          <label htmlFor="driver-licenceCategory" className={labelClass}>
            Licence category
          </label>
          <OptionSelect
            {...fieldProps('licenceCategory')}
            options={licenceCategories}
            placeholder="Choose a licence category"
          />
          <FieldError field="licenceCategory" message={fieldErrors.licenceCategory} />
        </div>
      </div>

      <div className="sm:w-1/2 sm:pr-2.5">
        <label htmlFor="driver-licenceExpiry" className={labelClass}>
          Licence expiry date
        </label>
        <input {...fieldProps('licenceExpiry')} type="date" required min={today} />
        <FieldError field="licenceExpiry" message={fieldErrors.licenceExpiry} />
      </div>

      <p className="text-sm text-gray-500">
        Drivers don't get an account on JoyRide: this only records them for your company.
      </p>

      {formError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(formError, 'Could not register the driver. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={save.isPending} className={primaryButton}>
          {save.isPending ? 'Registering…' : 'Register driver'}
        </button>
      </div>
    </form>
  )
}

function FieldError({ field, message }: { field: Field; message?: string }) {
  if (!message) return null
  return (
    <p id={`driver-${field}-error`} className="mt-1 text-sm text-red-700">
      {message}
    </p>
  )
}
