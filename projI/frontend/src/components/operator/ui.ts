import { ApiError } from '../../services/ApiError'

/** Primary button of the operator pages: navy, with the corners cut on hover (clip-corners, in index.css). */
export const primaryButton =
  'clip-corners bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/** Secondary button: outlined, like Log out in the navbar. */
export const secondaryButton =
  'clip-corners border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-brand-navy hover:bg-gray-50 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/** The message to show for a failed request: the API's reason when it gave one. */
export function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) return error.detail ?? error.title
  return fallback
}
