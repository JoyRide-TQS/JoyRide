import { useState, type ChangeEvent, type FormEvent, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { primaryButton } from '../../components/operator/ui'
import { ApiError } from '../../services/ApiError'
import { companyRulesKeys, getCompanyRules, saveCompanyRules } from '../../services/companyRules'
import type { CompanyRules } from '../../types/operator'

type Field = keyof CompanyRules
type Values = Record<Field, string>

const inputClass =
  'block w-full border bg-white px-3 py-2 pr-14 text-sm text-gray-900 focus:border-brand-navy focus:outline-none ' +
  'focus:ring-1 focus:ring-brand-navy'

/**
 * The rules of use of the operator's company (SCRUM-70): how long its trips may last, when bookings close, how long
 * tourists have to pay, the minimum energy level of its battery vehicles and the gap a vehicle or driver needs between
 * two trips. Until the company saves its own, they are the platform's defaults (AC1). Saving applies them to new
 * trips, bookings and assignments; existing ones keep theirs (AC12). Hub opening hours and maximum vehicles are set
 * on each hub, and prices on each trip.
 */
export function RulesPage() {
  const rules = useQuery({ queryKey: companyRulesKeys.all, queryFn: ({ signal }) => getCompanyRules(signal) })

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Rules of use" />
      <p className="mt-3 max-w-2xl text-gray-600">
        Changes apply to new trips, bookings and assignments. Opening hours and vehicle limits are set on each hub,
        prices on each trip.
      </p>

      {rules.isPending && <LoadingBlocks label="Loading the rules" count={3} />}
      {rules.isError && (
        <LoadError title="Could not load the rules" error={rules.error} onRetry={() => void rules.refetch()} />
      )}
      {/* Keyed by the loaded rules, so the form starts again from what was saved */}
      {rules.data && <RulesForm key={JSON.stringify(rules.data)} rules={rules.data} />}
    </div>
  )
}

function RulesForm({ rules }: { rules: CompanyRules }) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState<Values>(() => toValues(rules))
  const [saved, setSaved] = useState(false)

  const save = useMutation({
    mutationFn: (input: CompanyRules) => saveCompanyRules(input),
    onSuccess: (result) => {
      queryClient.setQueryData(companyRulesKeys.all, result)
      setSaved(true)
    },
  })
  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {}
  const formError = save.isError && Object.keys(fieldErrors).length === 0 ? save.error : null

  function set(field: Field, value: string) {
    setSaved(false)
    setValues((current) => ({ ...current, [field]: value }))
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSaved(false)
    save.mutate(toRules(values))
  }

  function field(name: Field, label: string, unit: string, hint?: string, error = fieldErrors[name]) {
    const id = `rules-${name}`
    return (
      <div>
        <label htmlFor={id} className="block text-sm font-medium text-gray-700">
          {label}
        </label>
        <div className="relative mt-1">
          <input
            id={id}
            name={name}
            type="number"
            inputMode="decimal"
            step={name === 'minEnergyLevel' ? '0.01' : '1'}
            required
            value={values[name]}
            onChange={(event: ChangeEvent<HTMLInputElement>) => set(name, event.target.value)}
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? `${id}-error` : hint ? `${id}-hint` : undefined}
            className={`${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`}
          />
          <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-sm text-gray-500">
            {unit}
          </span>
        </div>
        {error ? (
          <p id={`${id}-error`} className="mt-1 text-sm text-red-700">
            {error}
          </p>
        ) : (
          hint && (
            <p id={`${id}-hint`} className="mt-1 text-xs text-gray-500">
              {hint}
            </p>
          )
        )}
      </div>
    )
  }

  return (
    <form onSubmit={handleSubmit} className="mt-8 max-w-3xl space-y-6">
      {saved && (
        <Notice tone="success" onDismiss={() => setSaved(false)}>
          The rules were saved. They apply to new trips, bookings and assignments.
        </Notice>
      )}
      {formError && (
        <Notice tone="error" onDismiss={() => save.reset()}>
          {formError instanceof ApiError ? (formError.detail ?? formError.title) : 'Could not save the rules.'}
        </Notice>
      )}

      <Group title="Trips">
        {field('minTripMinutes', 'Shortest trip', 'min', formatMinutes(values.minTripMinutes))}
        {field('maxTripMinutes', 'Longest trip', 'min', formatMinutes(values.maxTripMinutes),
          fieldErrors.maxTripMinutes ?? fieldErrors.minTripMinutesAtMostMax)}
      </Group>

      <Group title="Bookings">
        {field('bookingCutoffMinutes', 'Bookings close before departure', 'min')}
        {field('paymentHoldMinutes', 'Time to pay a booking', 'min')}
      </Group>

      <Group title="Vehicles and drivers">
        {field('minEnergyLevel', 'Minimum energy of electric vehicles', '%', 'Diesel and petrol vehicles are not held to it.')}
        {field('turnaroundGapMinutes', 'Time between two trips', 'min', 'For the same vehicle or driver.')}
      </Group>

      <div className="flex justify-end">
        <button type="submit" className={primaryButton} disabled={save.isPending}>
          {save.isPending ? 'Saving…' : 'Save rules'}
        </button>
      </div>
    </form>
  )
}

function Group({ title, children }: { title: string; children: ReactNode }) {
  return (
    <fieldset className="border border-gray-200 bg-white px-6 py-5">
      <legend className="px-2 text-sm font-semibold tracking-wide text-brand-navy uppercase">{title}</legend>
      <div className="grid gap-5 sm:grid-cols-2">{children}</div>
    </fieldset>
  )
}

function toValues(rules: CompanyRules): Values {
  return {
    minTripMinutes: String(rules.minTripMinutes),
    maxTripMinutes: String(rules.maxTripMinutes),
    bookingCutoffMinutes: String(rules.bookingCutoffMinutes),
    paymentHoldMinutes: String(rules.paymentHoldMinutes),
    minEnergyLevel: String(rules.minEnergyLevel),
    turnaroundGapMinutes: String(rules.turnaroundGapMinutes),
  }
}

/** The values as numbers; the fields are required, and the backend refuses any value out of range. */
function toRules(values: Values): CompanyRules {
  return {
    minTripMinutes: Number(values.minTripMinutes),
    maxTripMinutes: Number(values.maxTripMinutes),
    bookingCutoffMinutes: Number(values.bookingCutoffMinutes),
    paymentHoldMinutes: Number(values.paymentHoldMinutes),
    minEnergyLevel: Number(values.minEnergyLevel),
    turnaroundGapMinutes: Number(values.turnaroundGapMinutes),
  }
}

/** "= 8 h" or "= 1 h 30 min" under a number of minutes, when that reads more easily. */
function formatMinutes(value: string): string | undefined {
  const minutes = Number(value)
  if (!Number.isInteger(minutes) || minutes < 60) return undefined
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest === 0 ? `= ${hours} h` : `= ${hours} h ${rest} min`
}
