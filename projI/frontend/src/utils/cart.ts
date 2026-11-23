import type { BookingDetails } from '../types/booking'

/** An item of the cart: a booking of a single trip, or a whole itinerary (paid in one step, BR25). */
export type CartItem =
  | { kind: 'trip'; key: string; booking: BookingDetails; price: number; expiresAt: string }
  | {
      kind: 'itinerary'
      key: string
      itineraryId: string
      /** One booking per trip, in chronological order */
      bookings: BookingDetails[]
      /** Seats of the group, the same on every trip */
      seats: number
      /** The sum of its bookings: each company gets the price of its own trips */
      price: number
      /** The soonest end of the time to pay of its bookings (they are made together) */
      expiresAt: string
    }

/**
 * Groups the cart's bookings into items, in the order the API lists them (newest first): each single trip is an item,
 * and all the bookings of one itinerary make one item.
 */
export function toCartItems(bookings: BookingDetails[]): CartItem[] {
  const items: CartItem[] = []
  const itineraries = new Map<string, BookingDetails[]>()
  for (const booking of bookings) {
    if (booking.itineraryId === null) {
      items.push({ kind: 'trip', key: booking.id, booking, price: booking.price, expiresAt: booking.expiresAt })
      continue
    }
    const group = itineraries.get(booking.itineraryId)
    if (group) {
      group.push(booking)
      continue
    }
    const newGroup = [booking]
    itineraries.set(booking.itineraryId, newGroup)
    items.push({
      kind: 'itinerary',
      key: booking.itineraryId,
      itineraryId: booking.itineraryId,
      bookings: newGroup,
      seats: booking.seats,
      price: 0,
      expiresAt: booking.expiresAt,
    })
  }
  return items.map((item) => (item.kind === 'itinerary' ? completeItinerary(item) : item))
}

function completeItinerary(item: Extract<CartItem, { kind: 'itinerary' }>): CartItem {
  const bookings = [...item.bookings].sort((a, b) => a.trip.startTime.localeCompare(b.trip.startTime))
  const expiresAt = bookings.map((booking) => booking.expiresAt).sort()[0]
  return { ...item, bookings, price: sumPrices(bookings.map((booking) => booking.price)), expiresAt }
}

/** Every booking of the items, to pay them in one payment. */
export function bookingIdsOf(items: CartItem[]): string[] {
  return items.flatMap((item) => (item.kind === 'trip' ? [item.booking.id] : item.bookings.map((b) => b.id)))
}

/** The total of the items, to the cent (the backend charges the same sum). */
export function cartTotal(items: CartItem[]): number {
  return sumPrices(items.map((item) => item.price))
}

/** Sums euro amounts in whole cents, so 0.1 + 0.2 is 0.30, not 0.30000000000000004. */
function sumPrices(prices: number[]): number {
  return prices.reduce((cents, price) => cents + Math.round(price * 100), 0) / 100
}

/** Whole minutes left to pay, rounded up ("1 min left" until the very end); 0 once the time is over. */
export function minutesLeft(expiresAt: string, now: number): number {
  return Math.max(0, Math.ceil((new Date(expiresAt).getTime() - now) / 60_000))
}
