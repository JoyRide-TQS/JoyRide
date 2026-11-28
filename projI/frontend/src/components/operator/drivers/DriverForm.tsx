import { useState, type ChangeEvent, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useVehicleOptions } from '../../../hooks/useVehicleOptions'
import { ApiError } from '../../../services/ApiError'
import { driverKeys, registerDriver } from '../../../services/drivers'
import type { Driver, DriverInput } from '../../../types/operator'
import { todayInLisbon } from '../../../utils/licence'
import { errorMessage, primaryButton, secondaryButton } from '../../shared/ui'

type Field = keyof DriverInput

/** The text fields, as typed; the licence categories are ticked apart. */
type TextField = Exclude<Field, 'licenceCategories'>
type Values = Record<TextField, string>

const EMPTY: Values = {
  firstName: '',
  lastName: '',
  licenceNumber: '',
  licenceExpiry: '',
}

const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none disabled:cursor-not-allowed disabled:bg-gray-50 disabled:text-gray-500'
const labelClass = 'block text-sm font-medium text-gray-700'

/** The checkboxes only offer the values the backend listed, so the cast holds; the backend checks them again. */
function toInput(values: Values, categories: string[]): DriverInput {
  return {
    firstName: values.firstName.trim(),
    lastName: values.lastName.trim(),
    licenceNumber: values.licenceNumber.trim().toUpperCase(),
    licenceCategories: categories as DriverInput['licenceCategories'],
    licenceExpiry: values.licenceExpiry,
  }
}

interface DriverFormProps {
  onCancel: () => void
  onSaved: (driver: Driver) => void
}

/**
 * Registers a driver of the operator's company (SCRUM-53). Drivers get no account on JoyRide. The licence categories
 * come from the backend, and a driver holds one or more of them (SCRUM-56), and the date picker starts at today in Lisbon, as an expired licence is refused (BR34). The
 * API checks everything: its answer is shown next to the field it is about (400), or above the buttons for a licence
 * number the company already registered (409) or an expired licence (422).
 */
export function DriverForm({ onCancel, onSaved }: DriverFormProps) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(EMPTY)
  const [categories, setCategories] = useState<string[]>([])
  const [noCategory, setNoCategory] = useState(false)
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

  function set(field: TextField, value: string) {
    setValues((current) => ({ ...current, [field]: value }))
  }

  function toggleCategory(category: string, held: boolean) {
    setNoCategory(false)
    setCategories((current) => (held ? [...current, category] : current.filter((value) => value !== category)))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    // A checkbox group can't be "required" in HTML: the form says so itself, and the backend checks it again
    if (categories.length === 0) {
      setNoCategory(true)
      return
    }
    save.mutate(toInput(values, categories))
  }

  const categoryError = noCategory ? 'Tick at least one licence category.' : fieldErrors.licenceCategories

  function fieldProps(field: TextField) {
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
          <label htmlFor="driver-licenceExpiry" className={labelClass}>
            Licence expiry date
          </label>
          <input {...fieldProps('licenceExpiry')} type="date" required min={today} />
          <FieldError field="licenceExpiry" message={fieldErrors.licenceExpiry} />
        </div>
      </div>

      <fieldset
        aria-invalid={categoryError ? true : undefined}
        aria-describedby={categoryError ? 'driver-licenceCategories-error' : 'driver-licenceCategories-hint'}
      >
        <legend className={labelClass}>Licence categories</legend>
        <p id="driver-licenceCategories-hint" className="mt-0.5 text-sm text-gray-500">
          Tick every category on the licence: the driver only drives vehicles that require one of them.
        </p>
        {licenceCategories.isPending && <p className="mt-2 text-sm text-gray-500">Loading the categories…</p>}
        {licenceCategories.isError && (
          <p className="mt-2 text-sm text-red-700">Could not load the licence categories. Try again later.</p>
        )}
        {licenceCategories.data && (
          <div className="mt-2 grid gap-2 sm:grid-cols-2">
            {licenceCategories.data.map((option) => (
              <label
                key={option.value}
                className="flex cursor-pointer items-center gap-2 border border-gray-200 px-3 py-2 text-sm hover:bg-gray-50 has-checked:border-brand-navy has-checked:bg-brand-navy/5"
              >
                <input
                  type="checkbox"
                  name="licenceCategories"
                  value={option.value}
                  checked={categories.includes(option.value)}
                  onChange={(event) => toggleCategory(option.value, event.target.checked)}
                  className="h-4 w-4 accent-brand-navy"
                />
                {option.label}
              </label>
            ))}
          </div>
        )}
        <FieldError field="licenceCategories" message={categoryError} />
      </fieldset>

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
