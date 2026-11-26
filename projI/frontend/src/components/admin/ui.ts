/**
 * Look of the admin tables (SCRUM-48): angular, no rounded corners or shadows, a navy band on top, a navy-tinted
 * header and a yellow hover. Only the admin pages use these.
 */

/** The table's card: a navy band on top. */
export const tableCard = 'mt-6 overflow-x-auto border border-gray-200 border-t-4 border-t-brand-navy bg-white'

export const tableHead =
  'border-b border-gray-200 bg-brand-navy/5 text-xs font-semibold tracking-wide text-brand-navy uppercase'

export const tableRow = 'hover:bg-brand-yellow/10'

const rowButtonBase =
  'clip-corners border border-gray-300 bg-white px-3 py-1.5 text-xs font-medium ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/** A small action in a table row (Edit, Roles, Activate). */
export const rowButton = `${rowButtonBase} text-brand-navy hover:bg-gray-50`

/** The confirm button of a destructive action (Deactivate), in its confirmation dialog. */
export const dangerButton =
  'clip-corners bg-red-700 px-4 py-2 text-sm font-medium text-white hover:bg-red-800 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

/** A destructive action in a table row (Deactivate). */
export const dangerRowButton = `${rowButtonBase} text-red-700 hover:bg-red-50`
