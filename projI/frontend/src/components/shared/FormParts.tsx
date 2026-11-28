import type { InputHTMLAttributes, ReactNode } from 'react'
import { errorAttributes, labelClass } from './form'
import { primaryButton, secondaryButton } from './ui'

/** The API's message about one input (400), under it; its id is the input's id followed by "-error". */
export function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null
  return (
    <p id={`${id}-error`} className="mt-1 text-sm text-red-700">
      {message}
    </p>
  )
}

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
        {...errorAttributes(id, error)}
      />
      {hint && !error && <p className="mt-1 text-xs text-gray-500">{hint}</p>}
      <FieldError id={id} message={error} />
    </div>
  )
}

/**
 * The reason a whole form or action was refused, when it is not about one field; nothing without a message. An
 * optional title says what failed ("Could not book this trip").
 */
export function FormError({ message, title, className = '' }: { message: string | null; title?: string; className?: string }) {
  if (!message) return null
  return (
    <div role="alert" className={`border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800 ${className}`}>
      {title && <p className="font-semibold">{title}</p>}
      <p className={title ? 'mt-0.5' : undefined}>{message}</p>
    </div>
  )
}

interface FormActionsProps {
  /** The submit button's text ("Register hub") */
  submitLabel: string
  /** Its text while the form is sent */
  pendingLabel?: string
  pending: boolean
  /** Also disables the submit button, e.g. while nothing changed */
  disabled?: boolean
  cancelLabel?: string
  onCancel: () => void
}

/** The end of a form, under a thin line: Cancel, and the button that sends the form. */
export function FormActions({
  submitLabel,
  pendingLabel = 'Saving…',
  pending,
  disabled = false,
  cancelLabel = 'Cancel',
  onCancel,
}: FormActionsProps) {
  return (
    <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
      <button type="button" onClick={onCancel} className={secondaryButton}>
        {cancelLabel}
      </button>
      <button type="submit" disabled={pending || disabled} className={primaryButton}>
        {pending ? pendingLabel : submitLabel}
      </button>
    </div>
  )
}
