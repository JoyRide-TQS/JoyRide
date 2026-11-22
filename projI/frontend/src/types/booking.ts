/**
 * A booking state code (backend: BookingState, stored in the booking_status table), e.g. PENDING_PAYMENT or EXPIRED.
 * A plain string that always comes from the API, so a state added to the backend works here without changes.
 */
export type BookingStatus = string

/** A tourist's booking, as returned by the bookings API (backend: BookingResponse). */
export interface Booking {
  id: string
  tripId: string
  seats: number
  /** Seats times the trip's price per seat */
  price: number
  status: BookingStatus
  /** End of the 15 minutes to pay an unpaid booking (BR15) */
  expiresAt: string
}
