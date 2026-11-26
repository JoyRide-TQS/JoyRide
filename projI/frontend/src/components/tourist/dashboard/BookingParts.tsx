import type { DashboardBooking } from '../../../types/dashboard'
import { methodLabel } from '../../../utils/dashboard'
import { formatPrice } from '../../../utils/tripFormat'

const STATUSES = {
  completed: { label: 'Completed', colours: 'bg-gray-100 text-gray-700' },
  upcoming: { label: 'Upcoming', colours: 'bg-brand-yellow/30 text-brand-navy' },
  underWay: { label: 'Under way', colours: 'bg-brand-orange/20 text-brand-navy' },
}

/** Completed, upcoming, or under way (it started, so it can no longer be cancelled). */
function statusOf(booking: DashboardBooking) {
  if (booking.status === 'COMPLETED') return STATUSES.completed
  return booking.cancellable ? STATUSES.upcoming : STATUSES.underWay
}

export function StatusBadge({ booking }: { booking: DashboardBooking }) {
  const { label, colours } = statusOf(booking)
  return <span className={`inline-block px-2 py-0.5 text-xs font-semibold ${colours}`}>{label}</span>
}

/**
 * AC2: how it was paid and the payment's status, with this booking's share of it and its code; for an itinerary,
 * paid in one payment (BR25), "paid together" (each trip shows its own price and code).
 */
export function PaymentLine({ booking, together = false }: { booking: DashboardBooking; together?: boolean }) {
  const { payment } = booking
  return (
    <div className="text-sm">
      <p className="text-gray-700">
        <span className="font-medium text-green-700">{payment.status === 'REFUNDED' ? 'Refunded' : 'Paid'}</span>
        {' · '}
        {methodLabel(payment.method)}
        {together ? ' · paid together' : ` · ${formatPrice(payment.amount)}`}
      </p>
      {!together && booking.code && <p className="mt-0.5 text-xs text-gray-500">Code {booking.code}</p>}
    </div>
  )
}

interface CancelButtonProps {
  /** What it cancels, for screen readers (e.g. "Cancel Sunset on the Ria") */
  label: string
  text?: string
  onClick: () => void
  disabled: boolean
}

export function CancelButton({ label, text = 'Cancel', onClick, disabled }: CancelButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-label={label}
      className="clip-corners border border-gray-300 bg-white px-3 py-1.5 text-sm font-medium text-red-700 hover:border-red-300 hover:bg-red-50 disabled:opacity-50"
    >
      {text}
    </button>
  )
}

interface ReportProblemButtonProps {
  /** The trip whose vehicle it reports, for screen readers */
  tripTitle: string
  onClick: () => void
}

/** Opens the report of a problem with the trip's vehicle (SCRUM-65). */
export function ReportProblemButton({ tripTitle, onClick }: ReportProblemButtonProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label={`Report a problem with ${tripTitle}`}
      className="clip-corners border border-gray-300 bg-white px-3 py-1.5 text-sm font-medium text-brand-navy hover:border-brand-navy hover:bg-gray-50"
    >
      Report a problem
    </button>
  )
}
