import type { ChargeEntry, DashboardBooking, DashboardItinerary, PaymentMethod } from '../types/dashboard'
import { codeLabel } from './tripFormat'

/** An item of the bookings list: a single trip, or the trips of one itinerary together. */
export type BookingItem =
  | { kind: 'trip'; key: string; booking: DashboardBooking }
  | {
      kind: 'itinerary'
      key: string
      itineraryId: string
      /** In the order they leave */
      bookings: DashboardBooking[]
      /** Whether the whole itinerary can be cancelled now (the backend decides) */
      cancellable: boolean
    }

/**
 * Groups the bookings of a section into items, keeping the order the API lists them in: each single trip is an item,
 * and the trips of one itinerary make one item, where its first listed trip is.
 */
export function toBookingItems(bookings: DashboardBooking[], itineraries: DashboardItinerary[]): BookingItem[] {
  const cancellable = new Map(itineraries.map((itinerary) => [itinerary.id, itinerary.cancellable]))
  const items: BookingItem[] = []
  const groups = new Map<string, DashboardBooking[]>()
  for (const booking of bookings) {
    if (booking.itineraryId === null) {
      items.push({ kind: 'trip', key: booking.id, booking })
      continue
    }
    const group = groups.get(booking.itineraryId)
    if (group) {
      group.push(booking)
      continue
    }
    const newGroup = [booking]
    groups.set(booking.itineraryId, newGroup)
    items.push({
      kind: 'itinerary',
      key: booking.itineraryId,
      itineraryId: booking.itineraryId,
      bookings: newGroup,
      cancellable: cancellable.get(booking.itineraryId) ?? false,
    })
  }
  return items.map((item) =>
    item.kind === 'itinerary'
      ? { ...item, bookings: [...item.bookings].sort((a, b) => a.trip.startTime.localeCompare(b.trip.startTime)) }
      : item,
  )
}

/** Only a completed trip's vehicle can be reported (SCRUM-65), as the backend checks. */
export function isReportable(booking: DashboardBooking): boolean {
  return booking.status === 'COMPLETED'
}

/** BR16: what cancelling the booking now gives back, rounded down to the cent, as the backend refunds it. */
export function refundIfCancelledNow(booking: DashboardBooking): number {
  const percent = booking.refundPercentNow ?? 0
  return Math.floor((Math.round(booking.price * 100) * percent) / 100) / 100
}

const METHODS: Record<string, string> = {
  CARD: 'Card',
  MB_WAY: 'MB WAY',
  CASH: 'Cash',
  CARD_IN_PERSON: 'Card, in person',
}

/** "Card", "MB WAY"; a method the web UI does not know yet is shown from its code. */
export function methodLabel(method: PaymentMethod | null): string {
  if (method === null) return 'Unknown method'
  return METHODS[method] ?? codeLabel(method)
}

/** What a payment or refund was for: the trip, or the itinerary and its number of trips. */
export function chargeDescription(entry: ChargeEntry): string {
  const titles = entry.tripTitles
  if (entry.type === 'PAYMENT' && titles.length > 1) {
    const what = entry.itineraryId === null ? 'trips' : 'trips of an itinerary'
    return `${titles.length} ${what}`
  }
  return titles[0] ?? 'Trip'
}
