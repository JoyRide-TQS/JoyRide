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
}

/** A hub to register or the new values of a hub to edit (backend: HubRequest). The company is never sent. */
export type HubInput = Omit<Hub, 'id'>

/** The states of the vehicle lifecycle (backend: VehicleState). */
export type VehicleState = 'AVAILABLE' | 'RESERVED' | 'IN_USE' | 'UNDER_MAINTENANCE' | 'INACTIVE' | 'RETIRED'

/** A vehicle of the operator's fleet, as returned by GET /api/v1/vehicles (backend: VehicleResponse). */
export interface Vehicle {
  id: string
  code: string
  type: VehicleType | null
  hubId: string | null
  state: VehicleState
  /** Battery or tank level in percent, from the telemetry; null until the vehicle reports one */
  energyLevel: number | null
  repairable: boolean
}
