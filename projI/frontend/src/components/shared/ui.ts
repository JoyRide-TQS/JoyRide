/**
 * Buttons and classes shared by every area (tourist, operator, admin). The admin tables add their own look in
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

/** The tourist pages' bigger buttons (confirmations, empty states, the payment result), navy or outlined. */
export const largePrimaryButton = 'clip-corners bg-brand-navy px-5 py-2.5 font-medium text-white hover:bg-brand-navy/85'
export const largeSecondaryButton =
  'clip-corners border border-gray-300 px-5 py-2.5 font-medium text-brand-navy hover:bg-gray-50'

/** The main action of a summary, across its whole width (Pay, Book itinerary). */
export const wideButton =
  'clip-corners w-full bg-brand-navy px-6 py-3.5 text-lg font-semibold text-white hover:bg-brand-navy/85 ' +
  'disabled:cursor-not-allowed disabled:opacity-50'

/** The confirm button of an action that destroys or cannot be undone (Cancel trip, Deactivate). */
export const dangerButton =
  'clip-corners bg-red-700 px-4 py-2 text-sm font-medium text-white hover:bg-red-800 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/**
 * A card's main link, whose click area covers the whole card (the card is `relative`); other buttons on the card
 * need `relative z-10` to stay clickable above it.
 */
export const wholeCardLink =
  'after:absolute after:inset-0 focus-visible:outline-none focus-visible:after:outline-2 ' +
  'focus-visible:after:outline-offset-2 focus-visible:after:outline-brand-navy'
