import { ApiError } from '../../services/ApiError'

/**
 * Buttons and helpers shared by every area (tourist, operator, admin). The admin tables add their own look in
 * components/admin/ui.ts.
 */

/** Primary button: navy, with the corners cut on hover (clip-corners, in index.css). */
export const primaryButton =
  'clip-corners bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/** Secondary button: outlined, like Log out in the navbar. */
export const secondaryButton =
  'clip-corners border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-brand-navy hover:bg-gray-50 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/**
 * A card's main link, whose click area covers the whole card (the card is `relative`); other buttons on the card
 * need `relative z-10` to stay clickable above it.
 */
export const wholeCardLink =
  'after:absolute after:inset-0 focus-visible:outline-none focus-visible:after:outline-2 ' +
  'focus-visible:after:outline-offset-2 focus-visible:after:outline-brand-navy'

/** The message to show for a failed request: the API's reason when it gave one. */
export function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) return error.detail ?? error.title
  return fallback
}
