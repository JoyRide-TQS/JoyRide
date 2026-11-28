/** Classes and helpers of the forms; their components (FieldError, FormField, FormError) are in FormParts.tsx. */
import { ApiError } from '../../services/ApiError'
import { errorMessage } from './ui'

/** The look of every text input, select and textarea of the forms; add the border colour (see errorAttributes). */
export const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none disabled:cursor-not-allowed disabled:bg-gray-50 disabled:text-gray-500'
export const labelClass = 'block text-sm font-medium text-gray-700'

/**
 * What an input with the given id needs to show the API's error about it: marked invalid, described by the message
 * under it (FieldError with the same id) and with a red border.
 */
export function errorAttributes(id: string, error?: string) {
  return {
    'aria-invalid': error ? true : undefined,
    'aria-describedby': error ? `${id}-error` : undefined,
    className: `${inputClass} ${error ? 'border-red-400' : 'border-gray-300'}`,
  } as const
}

/**
 * Splits a failed save into the API's messages per field (shown under the inputs) and, when the API did not refuse a
 * field (409, 422, 502, or no answer), the message for the whole form.
 */
export function formErrors(save: { isError: boolean; error: unknown }, fallback: string) {
  const fieldErrors: Record<string, string> = save.error instanceof ApiError ? save.error.fieldErrors : {}
  const formError = save.isError && Object.keys(fieldErrors).length === 0 ? errorMessage(save.error, fallback) : null
  return { fieldErrors, formError }
}
