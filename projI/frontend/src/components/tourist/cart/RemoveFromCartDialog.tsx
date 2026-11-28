import { seatsLabel } from '../../../utils/tripFormat'
import { ConfirmDialog } from '../../shared/ConfirmDialog'
import type { CartRemoval } from './useCartRemoval'

interface RemoveFromCartDialogProps {
  removal: CartRemoval | null
  removing: boolean
  onConfirm: () => void
  onClose: () => void
}

/**
 * Asks before taking an item out of the cart (SCRUM-61): the booking is cancelled for good and its seats go back to
 * other tourists. Nothing was paid, so nothing is charged or refunded.
 */
export function RemoveFromCartDialog({ removal, removing, onConfirm, onClose }: RemoveFromCartDialogProps) {
  const { title, text } = removal ? wording(removal) : { title: '', text: '' }
  return (
    <ConfirmDialog
      open={removal !== null}
      title={title}
      confirmLabel="Remove"
      pendingLabel="Removing…"
      pending={removing}
      cancelLabel="Keep it"
      onCancel={onClose}
      onConfirm={onConfirm}
    >
      <p className="text-sm text-gray-700">{text}</p>
      <p className="mt-2 text-sm text-gray-500">Nothing was paid, so nothing is charged.</p>
    </ConfirmDialog>
  )
}

function wording(removal: CartRemoval): { title: string; text: string } {
  switch (removal.kind) {
    case 'trip':
      return {
        title: `Remove “${removal.booking.trip.title}”?`,
        text: `Your booking is cancelled and its ${seatsLabel(removal.booking.seats)} released.`,
      }
    case 'itinerary-trip':
      return removal.tripsInItinerary > 1
        ? {
            title: `Remove “${removal.booking.trip.title}” from the itinerary?`,
            text: 'Only this trip is cancelled and its seats released. The other trips of the itinerary stay in your cart and are paid together.',
          }
        : {
            title: `Remove “${removal.booking.trip.title}”?`,
            text: 'It is the last trip of the itinerary, so the itinerary is cancelled too and its seats released.',
          }
    case 'itinerary': {
      const count = removal.trips.length
      return {
        title: 'Remove the whole itinerary?',
        text: `All its ${count} ${count === 1 ? 'trip is' : 'trips are'} cancelled and their seats released.`,
      }
    }
  }
}
