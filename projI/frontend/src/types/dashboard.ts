import type { BookedTrip, BookingStatus } from './booking'
import type { PaymentStatus } from './payment'

/** How a payment was made (backend: PaymentMethodType), e.g. CARD or MB_WAY. */
export type PaymentMethod = string

/** The payment that paid a booking (backend: TouristDashboardResponse.BookingPayment). */
interface BookingPayment {
  id: string
  /** This booking's share of the payment: an itinerary or a cart is paid in one payment (BR25) */
  amount: number
  method: PaymentMethod | null
  status: PaymentStatus
}

/** A paid booking on the dashboard (backend: TouristDashboardResponse.DashboardBooking). */
export interface DashboardBooking {
  id: string
  seats: number
  price: number
  /** CONFIRMED (active) or COMPLETED (past) */
  status: BookingStatus
  code: string | null
  /** The itinerary it was booked with; null for a single trip */
  itineraryId: string | null
  trip: BookedTrip
  payment: BookingPayment
  /** Whether it can be cancelled now: paid, and its trip has not started */
  cancellable: boolean
  /** What cancelling it now gives back (BR16: 100, 50 or 0); null when it cannot be cancelled */
  refundPercentNow: number | null
  /** How its trip is really going */
  progress: TripProgress
}

/** A trip's state (backend: TripState): the operator starts and ends it, maybe late. */
export type TripState = 'SCHEDULED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED'

/** How a booked trip is really going (backend: TouristDashboardResponse.TripProgress). */
export interface TripProgress {
  state: TripState | null
  /** When it really started (an instant, ISO 8601); null until it starts */
  actualStart: string | null
  /** When it really ended; null until it ends */
  actualEnd: string | null
  /** Where its vehicle is (SCRUM-429): only while the trip is in progress, once the vehicle reported a position */
  vehicle: VehiclePosition | null
}

/** Where a trip's vehicle is, from its last telemetry reading (backend: TouristDashboardResponse.VehiclePosition). */
export interface VehiclePosition {
  latitude: number
  longitude: number
  /** When the vehicle sent that reading */
  updatedAt: string | null
}

/** An itinerary of the listed bookings (backend: TouristDashboardResponse.DashboardItinerary). */
export interface DashboardItinerary {
  id: string
  status: string
  /** Whether the whole itinerary can be cancelled now: booked, and none of its trips started */
  cancellable: boolean
}

/** A payment that went through, or a refund of a cancelled booking (backend: TouristDashboardResponse.ChargeEntry). */
export interface ChargeEntry {
  type: 'PAYMENT' | 'REFUND'
  id: string
  /** When the payment was made or the refund recorded */
  at: string
  amount: number
  /** How it was paid; for a refund, how the payment it goes back to was made */
  method: PaymentMethod | null
  /** The payment's status; null for a refund */
  paymentStatus: PaymentStatus | null
  /** Share of the booking's price given back (BR16); null for a payment */
  percent: number | null
  /** PENDING until the payment provider takes it, then SUCCEEDED; null for a payment */
  refundStatus: 'PENDING' | 'SUCCEEDED' | null
  /** The itinerary paid, or the itinerary of the refunded booking */
  itineraryId: string | null
  /** The trips paid (by start), or the trip of the refunded booking */
  tripTitles: string[]
}

/** The tourist's dashboard (backend: TouristDashboardResponse, SCRUM-68). */
export interface TouristDashboard {
  bookings: {
    /** Paid trips to take (CONFIRMED), soonest first */
    active: DashboardBooking[]
    /** Paid trips taken (COMPLETED), most recent first */
    past: DashboardBooking[]
    itineraries: DashboardItinerary[]
  }
  charges: {
    /** Newest first */
    entries: ChargeEntry[]
    totalPaid: number
    totalRefunded: number
    /** Paid minus refunded */
    totalSpent: number
  }
}
