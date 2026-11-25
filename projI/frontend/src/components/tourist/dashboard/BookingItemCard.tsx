import type { BookingItem } from '../../../utils/dashboard'
import { ItineraryCard } from './ItineraryCard'
import { SingleTripCard } from './SingleTripCard'
import type { DashboardCancellation } from './useDashboardCancel'

interface BookingItemCardProps {
  item: BookingItem
  /** "Cancel" was clicked: asks to cancel this (SCRUM-68 AC4) */
  onCancel: (cancellation: DashboardCancellation) => void
  /** A cancellation is on its way: the buttons are disabled */
  cancelling: boolean
}

/**
 * A paid booking on the dashboard, with its trip's image: a single trip, or an itinerary with its trips inside (paid
 * together, BR25). Each shows how it was paid, and the trips still ahead can be cancelled.
 */
export function BookingItemCard({ item, onCancel, cancelling }: BookingItemCardProps) {
  return item.kind === 'trip' ? (
    <SingleTripCard
      booking={item.booking}
      onCancel={() => onCancel({ kind: 'trip', booking: item.booking })}
      cancelling={cancelling}
    />
  ) : (
    <ItineraryCard item={item} onCancel={onCancel} cancelling={cancelling} />
  )
}
