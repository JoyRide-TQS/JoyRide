/** Vehicle types of the platform (backend: VehicleCategory). */
export type VehicleType = 'MOLICEIRO' | 'TUKTUK' | 'KART' | 'TOURIST_TRAIN'

/** A trip in the search results, as returned by GET /api/v1/trips (backend: TripSearchResponse). */
export interface TripSearchResult {
  id: string
  title: string
  companyName: string
  vehicleType: VehicleType
  /** Name of the hub the trip leaves from */
  departurePoint: string
  /** ISO instant, e.g. 2026-12-01T10:00:00Z */
  startTime: string
  durationMinutes: number
  /** Price per seat, in euros */
  price: number
  seatsLeft: number
  /** No seats left: shown, but cannot be selected (AC3) */
  full: boolean
}

/** Filters of the trip search; undefined means "any". */
export interface TripSearchFilters {
  /** Day of departure in Portuguese time, yyyy-MM-dd */
  date?: string
  companyId?: string
  vehicleType?: VehicleType
  /** Hub name */
  departurePoint?: string
}

/** Option of the departure point filter. */
export interface HubOption {
  name: string
  address: string
}

/** Option of the company filter. */
export interface CompanyOption {
  id: string
  name: string
}
