import type { InputHTMLAttributes, ReactNode } from 'react'

export const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none'
export const labelClass = 'block text-sm font-medium text-gray-700'

interface FormFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'onChange'> {
  /** Unique id of the input; the error message gets `${id}-error` */
  id: string
  label: string
  value: string
  onChange: (value: string) => void
  /** The API's message about this field (400), if any */
  error?: string
  hint?: ReactNode
}

/** A labelled text input with the API's error for it below. */
export function FormField({ id, label, value, onChange, error, hint, ...input }: FormFieldProps) {
  return (
    <div>
      <label htmlFor={id} className={labelClass}>
        {label}
      </label>
      <input
        {...input}
        id={id}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `${id}-error` : undefined}
        className={`${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`}
      />
      {hint && !error && <p className="mt-1 text-xs text-gray-500">{hint}</p>}
      {error && (
        <p id={`${id}-error`} className="mt-1 text-sm text-red-700">
          {error}
        </p>
      )}
    </div>
  )
}

/** The API's reason for refusing the form when it is not about one field (409, 422, 502). */
export function FormError({ message }: { message: string | null }) {
  if (!message) return null
  return (
    <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
      {message}
    </p>
  )
}
