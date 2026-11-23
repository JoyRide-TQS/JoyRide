import type { BookingStatus } from './booking'

/** A booking a cancellation cancelled, and what it gives back (backend: CancellationResponse.CancelledBooking). */
export interface CancelledBooking {
  id: string
  status: BookingStatus
  /** 100, 50 or 0 of what was paid, by the time left before the trip (BR16); 0 when it was not paid */
  refundPercent: number
  /** What is given back to the card, rounded down to the cent */
  refundAmount: number
}

/** What a cancellation did (backend: CancellationResponse): one booking, or those of an itinerary (SCRUM-61). */
export interface Cancellation {
  bookings: CancelledBooking[]
  totalRefund: number
}
