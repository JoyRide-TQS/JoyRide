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

/** The trip of a booking, as listed with it (backend: BookingDetailsResponse.Trip). */
export interface BookedTrip {
  id: string
  title: string
  companyName: string
  /** Null while the trip waits for another vehicle, e.g. its own was taken out of service (SCRUM-56) */
  vehicleType: string | null
  departurePoint: string
  startTime: string
  endTime: string
  /** Price of one seat */
  price: number
}

/** One of the tourist's bookings with its trip, e.g. in the cart (backend: BookingDetailsResponse). */
export interface BookingDetails {
  id: string
  seats: number
  /** Seats times the trip's price per seat */
  price: number
  /** An unpaid booking past its 15 minutes to pay is EXPIRED (BR15) */
  status: BookingStatus
  /** End of the 15 minutes to pay an unpaid booking (BR15) */
  expiresAt: string
  /** The itinerary it was booked with, paid together with its other bookings (BR25); null for a single trip */
  itineraryId: string | null
  trip: BookedTrip
}
