import type { VehicleType } from './trip'

/**
 * Where an itinerary is (backend: ItineraryState), e.g. DRAFT or BOOKED. A plain string that always comes from the
 * API, so a state added to the backend works here without changes.
 */
export type ItineraryStatus = string

/**
 * Whether a trip of an itinerary can still be booked (backend: TripAvailability), e.g. AVAILABLE, CANCELLED, CLOSED
 * or FULL. A plain string that always comes from the API, like its reason (see ItineraryTrip.unavailableReason).
 */
export type TripAvailability = string

/** A trip of an itinerary (backend: ItineraryTripResponse). */
export interface ItineraryTrip {
  tripId: string
  title: string
  companyName: string
  /** Null while the trip waits for another vehicle, e.g. its own was taken out of service (SCRUM-56) */
  vehicleType: VehicleType | null
  departurePoint: string
  startTime: string
  endTime: string
  /** Price of one seat */
  price: number
  seatsLeft: number
  availability: TripAvailability
  /** Why the trip cannot be booked any more (AC10), for the tourist; null while it is available */
  unavailableReason: string | null
}

/** A tourist's itinerary, as returned by the itineraries API (backend: ItineraryResponse). */
export interface Itinerary {
  id: string
  status: ItineraryStatus
  /** Seats of the group, booked on every trip */
  seats: number
  /** Price of every trip times the seats */
  totalPrice: number
  /** A draft with at least one trip, all of them available */
  bookable: boolean
  /** In chronological order */
  trips: ItineraryTrip[]
}
