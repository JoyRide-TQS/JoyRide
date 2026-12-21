import type { RouteStop } from './operator'

/** Vehicle types of the platform (backend: VehicleCategory). */
/**
 * A vehicle type code (backend: VehicleCategory), e.g. MOLICEIRO, TUKTUK, KART or TOURIST_TRAIN. A plain string, so
 * a type added to the backend works here without changes (with a default label, icon and colour).
 */
export type VehicleType = string

/** A trip in the search results, as returned by GET /api/v1/trips (backend: TripSearchResponse). */
export interface TripSearchResult {
  id: string
  title: string
  companyName: string
  vehicleType: VehicleType
  departurePoint: string
  startTime: string
  durationMinutes: number
  price: number
  seatsLeft: number
  full: boolean
}

/** Filters of the trip search, also kept in the page's URL; undefined means "any". */
export interface TripSearchFilters {
  date?: string
  companyId?: string
  vehicleType?: VehicleType
  departurePoint?: string
}

/** A choice of the departure point filter: a hub name and where the hubs with that name are. */
export interface DeparturePointOption {
  name: string
  addresses: string[]
}

/** A choice of the company filter. */
export interface CompanyOption {
  id: string
  name: string
}

/** The choices of the filters, as returned by GET /api/v1/trips/filter-options (backend: TripFilterOptionsResponse). */
export interface TripFilterOptions {
  departurePoints: DeparturePointOption[]
  companies: CompanyOption[]
  vehicleTypes: VehicleType[]
}

/** One trip, for its booking page, as returned by GET /api/v1/trips/{id} (backend: TripDetailsResponse). */
export interface TripDetails {
  id: string
  title: string
  companyName: string
  vehicleType: VehicleType
  departurePoint: string
  departureAddress: string | null
  startTime: string
  endTime: string
  durationMinutes: number
  /** Price of one seat */
  price: number
  seatsLeft: number
  full: boolean
  /** Most seats one person may book on this trip (BR33) */
  maxSeatsPerPerson: number
  /** Scheduled, not started and with at least its company's booking cutoff left before it departs (BR12) */
  bookable: boolean
  /** How long before the departure its company closes the bookings (BR12, SCRUM-70) */
  bookingCutoffMinutes: number
  /** How long its company holds the seats of an unpaid booking (BR15, SCRUM-471) */
  paymentHoldMinutes: number
  /** The stops of its route, in order: the first is the departure point; empty if it has no route */
  route: RouteStop[]
}
