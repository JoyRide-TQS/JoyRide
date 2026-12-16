import type { VehicleType } from './trip'

/** A hub of the operator's company, as returned by GET /api/v1/hubs (backend: HubResponse). */
export interface Hub {
  id: string
  name: string
  address: string
  latitude: number
  longitude: number
  /** Maximum number of vehicles the hub can store (BR4) */
  maxVehicles: number
  /** Time of day in Portuguese time, HH:mm */
  openingHours: string
  /** Time of day in Portuguese time, HH:mm; earlier than openingHours means the hub closes after midnight */
  closingHours: string
  /** Only in the answer to an edit: its scheduled trips now outside its opening hours (SCRUM-70 AC13) */
  scheduledTripsOutsideHours?: TripOutsideHours[]
}

/** A hub to register or the new values of a hub to edit (backend: HubRequest). The company is never sent. */
export type HubInput = Omit<Hub, 'id' | 'scheduledTripsOutsideHours'>

/** A scheduled trip outside a hub's new opening hours (backend: HubResponse.TripOutsideHours, SCRUM-70 AC13). */
export interface TripOutsideHours {
  id: string
  title: string
  /** Instants, ISO 8601 */
  scheduledStart: string
  scheduledEnd: string
}

/** The rules of use of the operator's company (backend: CompanyRulesResponse, SCRUM-70). Times in minutes. */
export interface CompanyRules {
  /** Shortest trip allowed (AC8) */
  minTripMinutes: number
  /** Longest trip allowed (AC8) */
  maxTripMinutes: number
  /** Bookings close this long before departure (BR12) */
  bookingCutoffMinutes: number
  /** Time a tourist has to pay a booking (BR15) */
  paymentHoldMinutes: number
  /** Minimum energy level, in %, of a battery vehicle to be assigned (BR7) */
  minEnergyLevel: number
  /** Time a vehicle or driver needs between two trips (BR8) */
  turnaroundGapMinutes: number
}

/** The states of the vehicle lifecycle (backend: VehicleState). */
export type VehicleState = 'AVAILABLE' | 'RESERVED' | 'IN_USE' | 'UNDER_MAINTENANCE' | 'INACTIVE' | 'RETIRED'

/** What powers a vehicle (backend: EnergyType). */
type EnergyType = 'ELECTRIC' | 'DIESEL' | 'PETROL' | 'HYBRID'

/** The driving licence a vehicle requires: the Portuguese licence classes, plus a boat licence (backend: LicenceCategory). */
export type LicenceCategory = 'AM' | 'A1' | 'A2' | 'A' | 'B' | 'C' | 'D' | 'BOAT'

/** A vehicle of the operator's fleet, as returned by GET /api/v1/vehicles (backend: VehicleResponse). */
export interface Vehicle {
  id: string
  code: string
  type: VehicleType | null
  /** Null only for vehicles stored before SCRUM-52 */
  energyType: EnergyType | null
  /** Null only for vehicles stored before SCRUM-52 */
  licenceCategory: LicenceCategory | null
  seatCapacity: number | null
  description: string | null
  hubId: string | null
  state: VehicleState
  /** Battery or tank level in percent, from the telemetry; null until the vehicle reports one */
  energyLevel: number | null
  repairable: boolean
  /** When the vehicle last sent telemetry (an instant, ISO 8601); null if it never did */
  lastTelemetryAt: string | null
  /** Whether it is locked, from the telemetry; null until it reports */
  locked: boolean | null
  /** Where it is (WGS84 degrees), from the telemetry; both null until it reports a position (SCRUM-429) */
  latitude: number | null
  longitude: number | null
  /**
   * Its current fault from the telemetry, e.g. FLAT_TIRE; null when it has none (SCRUM-264). Only shown: the vehicle
   * keeps its state, and the operator decides whether to open a maintenance ticket.
   */
  faultCode: string | null
  /** Null when there is no fault, or its severity is not known yet */
  faultSeverity: FaultSeverity | null
  /** Since when it has the fault (an instant, ISO 8601); null when it has none */
  faultSince: string | null
}

/** How serious a vehicle's fault is (backend: FaultSeverity). */
export type FaultSeverity = 'INFO' | 'WARNING' | 'CRITICAL'

/**
 * The new values of a vehicle to edit (backend: VehicleUpdateRequest). The code, the type, the state and the telemetry
 * are not editable.
 */
export interface VehicleUpdateInput {
  energyType: EnergyType
  licenceCategory: LicenceCategory
  /** At least 1, and at least the capacity of every scheduled trip of the vehicle */
  seatCapacity: number
  hubId: string
  description: string | null
}

/** A vehicle to register (backend: VehicleRequest). The company is the operator's own; the vehicle starts INACTIVE. */
export interface VehicleInput extends VehicleUpdateInput {
  /** Unique on the platform, ignoring case */
  code: string
  /** Set once: a vehicle never changes type */
  type: VehicleType
}

/**
 * A choice of a vehicle field, as returned by GET /api/v1/vehicle-types, /energy-types and /licence-categories
 * (backend: VehicleOptionResponse): the value the vehicle API takes and the label to show.
 */
export interface VehicleOption {
  value: string
  label: string
}

/**
 * A driver of the operator's company, as returned by GET /api/v1/drivers (backend: DriverResponse). Drivers have no
 * account on the platform.
 */
export interface Driver {
  id: string
  firstName: string
  lastName: string
  /** Stored trimmed, in capitals; registered once per company (BR34) */
  licenceNumber: string
  /** At least one, in the platform's order; the driver drives only vehicles that require one of them (SCRUM-56) */
  licenceCategories: LicenceCategory[]
  /** A date, YYYY-MM-DD */
  licenceExpiry: string
  /** The licence expired before today (Lisbon time), e.g. since the driver was registered */
  licenceExpired: boolean
}

/** A driver to register (backend: DriverRequest). The company is the operator's own. */
export type DriverInput = Omit<Driver, 'id' | 'licenceExpired'>

/** The states of a trip (backend: TripState). */
export type TripState = 'SCHEDULED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED'

/** A stop of a trip's route: a named point on the map (backend: RouteStopDto). */
export interface RouteStop {
  name: string
  latitude: number
  longitude: number
}

/** A trip of the operator's company, as returned by GET /api/v1/company/trips (backend: CompanyTripResponse). */
export interface CompanyTrip {
  id: string
  title: string
  hubId: string
  hubName: string
  /** The stops in order: the first is the departure point, the last the arrival point */
  route: RouteStop[]
  /** Instants, ISO 8601 */
  scheduledStart: string
  scheduledEnd: string
  durationMinutes: number
  capacity: number
  pricePerSeat: number
  state: TripState
  /** When the trip actually started; null until it starts (SCRUM-57). Instant, ISO 8601 */
  actualStart: string | null
  /** When the trip actually ended; null until it ends (SCRUM-57). Instant, ISO 8601 */
  actualEnd: string | null
  vehicleId: string | null
  /** The assigned vehicle's code; null until a vehicle is assigned (SCRUM-56) */
  vehicleCode: string | null
  driverId: string | null
  /** The assigned driver's first and last name; null until a driver is assigned (SCRUM-56) */
  driverName: string | null
  /** Tourists only find and book a trip once it has a vehicle and a driver (SCRUM-54 AC9) */
  visibleToTourists: boolean
}

/**
 * The vehicle, the driver or both to assign to a scheduled trip (backend: TripAssignmentRequest, SCRUM-56). What is
 * left out stays as it is on the trip.
 */
export interface TripAssignmentInput {
  vehicleId?: string
  driverId?: string
}

/** A trip to create (backend: TripRequest). The company is the operator's own; the trip starts SCHEDULED. */
export interface TripInput {
  title: string
  hubId: string
  /** At least a departure point and an arrival point */
  route: RouteStop[]
  /** Instants, ISO 8601; the end after the start, the start not in the past */
  scheduledStart: string
  scheduledEnd: string
  capacity: number
  pricePerSeat: number
}

/**
 * A correction of a trip's actual times (backend: TripTimesRequest, SCRUM-57): the start, the end (only of a completed
 * trip) or both; what is left out stays as it was. Instants, ISO 8601.
 */
export interface TripTimesInput {
  actualStart?: string
  actualEnd?: string
}

/** How urgent a maintenance ticket is; it sets the SLA deadline (BR29). */
export type MaintenancePriority = 'HIGH' | 'MEDIUM' | 'LOW'

export type MaintenanceTicketState = 'OPEN' | 'ASSIGNED' | 'IN_PROGRESS' | 'CLOSED' | 'CANCELLED'

/** How a ticket was closed (SCRUM-67): the vehicle was repaired, or it can't be and is retired. */
export type MaintenanceOutcome = 'REPAIRED' | 'NOT_REPAIRABLE'

/** A maintenance ticket of the operator's company (SCRUM-66), as GET /api/v1/maintenance-tickets returns it. */
export interface MaintenanceTicket {
  id: string
  vehicleId: string
  vehicleCode: string
  title: string
  description: string | null
  priority: MaintenancePriority
  state: MaintenanceTicketState
  /** ISO instants */
  openedAt: string
  slaDeadline: string
  /** An open ticket past its deadline; exactly at it is still on time (BR30). Never true once closed or cancelled */
  overdue: boolean
  /** ISO instant; null while open, and for a cancelled ticket (SCRUM-67) */
  closedAt: string | null
  /** Closed by the deadline (BR30); null until closed */
  slaMet: boolean | null
  outcome: MaintenanceOutcome | null
  /** The vehicle's state now, e.g. AVAILABLE once its last open ticket is closed */
  vehicleState: VehicleState
}

/** The body of POST /api/v1/maintenance-tickets. */
export interface MaintenanceTicketInput {
  vehicleId: string
  title: string
  description: string | null
  priority: MaintenancePriority
}

/** A vehicle on the operator's dashboard (backend: OperatorDashboardResponse.DashboardVehicle, SCRUM-69). */
export interface DashboardVehicle {
  id: string
  code: string
  type: VehicleType | null
  state: VehicleState
  hubId: string | null
  hubName: string | null
  energyLevel: number | null
  /** When the vehicle last sent telemetry; null if it never did. Instant, ISO 8601 */
  lastTelemetryAt: string | null
}

/** A trip of today or a future one on the operator's dashboard (backend: DashboardTrip, SCRUM-69). */
export interface DashboardTrip {
  id: string
  title: string
  /** Instants, ISO 8601 */
  scheduledStart: string
  scheduledEnd: string
  state: TripState
  /** Seats paid for, or still held by an unpaid booking within its 15 minutes (BR15) */
  bookedSeats: number
  capacity: number
  hubId: string | null
  hubName: string | null
  vehicleId: string | null
  vehicleCode: string | null
  driverId: string | null
  driverName: string | null
  /** A scheduled trip with no vehicle (AC9) */
  missingVehicle: boolean
  /** A scheduled trip with no driver (AC9) */
  missingDriver: boolean
}

/** An active maintenance ticket on the operator's dashboard (backend: DashboardTicket, SCRUM-69). */
export interface DashboardTicket {
  id: string
  title: string
  vehicleId: string
  vehicleCode: string
  state: MaintenanceTicketState
  priority: MaintenancePriority
  /** A technician took it: ASSIGNED or IN_PROGRESS (there are no technician records) */
  assigned: boolean
  /** Instant, ISO 8601 */
  slaDeadline: string
  /** Past its SLA deadline (BR30) */
  overdue: boolean
}

/** The operator's dashboard, as returned by GET /api/v1/company/dashboard (backend: OperatorDashboardResponse). */
export interface OperatorDashboard {
  /** Every vehicle state, 0 when none; retired vehicles are counted even when the list hides them */
  vehicleCounts: Record<VehicleState, number>
  vehicles: DashboardVehicle[]
  /** Today's trips (Lisbon time) in every state, by scheduled start */
  todayTrips: DashboardTrip[]
  /** The scheduled trips from tomorrow on, by scheduled start */
  futureTrips: DashboardTrip[]
  /** OPEN, ASSIGNED and IN_PROGRESS tickets, the earliest SLA deadline first */
  tickets: DashboardTicket[]
}

/** A day of the revenue dashboard (backend: RevenueDay, SCRUM-72); amounts in euros. */
export interface RevenueDay {
  /** yyyy-MM-dd, Lisbon time */
  day: string
  /** The company's part of the payments confirmed that day */
  received: number
  /** The refunds made that day, as a positive amount */
  refunded: number
  /** received minus refunded; negative when more was refunded */
  revenue: number
}

/** A trip of the revenue dashboard (backend: RevenueTrip). */
export interface RevenueTrip {
  tripId: string
  title: string
  /** First and last stops of the route */
  departure: string | null
  arrival: string | null
  /** Instant, ISO 8601 */
  scheduledStart: string
  /** The trip's vehicle now; null when it has none */
  vehicleCode: string | null
  revenue: number
}

/** A vehicle of the revenue dashboard (backend: RevenueVehicle); a null id adds up the trips without a vehicle. */
export interface RevenueVehicle {
  vehicleId: string | null
  code: string | null
  type: string | null
  revenue: number
}

/** A company's revenue in a period, as returned by GET /api/v1/companies/{id}/revenue (backend: RevenueResponse). */
export interface Revenue {
  /** First and last day of the period, both included, yyyy-MM-dd */
  from: string
  to: string
  total: number
  /** Only the days with money, oldest first */
  days: RevenueDay[]
  /** From the highest revenue to the lowest */
  trips: RevenueTrip[]
  vehicles: RevenueVehicle[]
}
