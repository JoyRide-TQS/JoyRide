import type { DashboardBooking } from '../../../types/dashboard'
import { refundIfCancelledNow } from '../../../utils/dashboard'
import { formatPrice } from '../../../utils/tripFormat'
import { ConfirmDialog } from '../../shared/ConfirmDialog'
import type { DashboardCancellation } from './useDashboardCancel'

interface CancelBookingDialogProps {
  cancellation: DashboardCancellation | null
  cancelling: boolean
  onConfirm: () => void
  onClose: () => void
}

/**
 * Asks before cancelling a paid booking or itinerary (SCRUM-68 AC4), saying what goes back now by BR16 (100% from 24
 * hours before the trip, 50% from 2 hours, nothing after; as the backend works it out). Cancelled trips leave the
 * dashboard; the refund joins the payment history.
 */
export function CancelBookingDialog({ cancellation, cancelling, onConfirm, onClose }: CancelBookingDialogProps) {
  const wording = cancellation ? wordingOf(cancellation) : { title: '', text: '' }
  const trips = cancellation ? tripsOf(cancellation) : []
  const refund = trips.reduce((sum, booking) => sum + refundIfCancelledNow(booking), 0)
  const paid = trips.reduce((sum, booking) => sum + booking.price, 0)

  return (
    <ConfirmDialog
      open={cancellation !== null}
      title={wording.title}
      confirmLabel={confirmLabel(cancellation)}
      pendingLabel="Cancelling…"
      pending={cancelling}
      danger
      cancelLabel="Keep it"
      onCancel={onClose}
      onConfirm={onConfirm}
    >
      <p className="text-sm text-gray-700">{wording.text}</p>
      <dl className="mt-4 space-y-1 border-l-4 border-brand-yellow bg-brand-yellow/10 py-3 pr-3 pl-4 text-sm">
        <div className="flex justify-between gap-4">
          <dt className="text-gray-700">Paid</dt>
          <dd className="font-medium text-brand-navy">{formatPrice(paid)}</dd>
        </div>
        <div className="flex justify-between gap-4">
          <dt className="text-gray-700">You get back{refundShare(trips)}</dt>
          <dd className="font-semibold text-brand-navy">{formatPrice(refund)}</dd>
        </div>
      </dl>
      <p className="mt-3 text-xs text-gray-500">
        100% back from 24 hours before the trip, 50% from 2 hours before, nothing after.
      </p>
    </ConfirmDialog>
  )
}

function tripsOf(cancellation: DashboardCancellation): DashboardBooking[] {
  return cancellation.kind === 'itinerary' ? cancellation.trips : [cancellation.booking]
}

/** " (50%)" when every trip gets the same share back; each trip has its own otherwise. */
function refundShare(trips: DashboardBooking[]): string {
  const shares = new Set(trips.map((booking) => booking.refundPercentNow ?? 0))
  return shares.size === 1 ? ` (${[...shares][0]}%)` : ''
}

function wordingOf(cancellation: DashboardCancellation): { title: string; text: string } {
  switch (cancellation.kind) {
    case 'trip':
      return {
        title: `Cancel “${cancellation.booking.trip.title}”?`,
        text: 'Your booking is cancelled for good and its seats go back to other tourists.',
      }
    case 'itinerary-trip':
      return cancellation.tripsInItinerary > 1
        ? {
            title: `Cancel “${cancellation.booking.trip.title}”?`,
            text: 'Only this trip is cancelled. The other trips of your itinerary stay booked.',
          }
        : {
            title: `Cancel “${cancellation.booking.trip.title}”?`,
            text: 'It is the last trip of your itinerary, so the itinerary is cancelled too.',
          }
    case 'itinerary': {
      const count = cancellation.trips.length
      return {
        title: 'Cancel the whole itinerary?',
        text: `All its ${count} ${count === 1 ? 'trip is' : 'trips are'} cancelled for good, each refunded by the time left before it.`,
      }
    }
  }
}

function confirmLabel(cancellation: DashboardCancellation | null): string {
  if (cancellation?.kind === 'itinerary') return 'Cancel itinerary'
  return cancellation?.kind === 'itinerary-trip' ? 'Cancel trip' : 'Cancel booking'
}
