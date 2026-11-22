import type { Vehicle, VehicleState } from '../types/operator'

/** The states in the order the fleet page lists them. */
export const VEHICLE_STATES: VehicleState[] = [
  'AVAILABLE',
  'RESERVED',
  'IN_USE',
  'UNDER_MAINTENANCE',
  'INACTIVE',
  'RETIRED',
]

export const STATE_LABELS: Record<VehicleState, string> = {
  AVAILABLE: 'Available',
  RESERVED: 'Reserved',
  IN_USE: 'In use',
  UNDER_MAINTENANCE: 'In maintenance',
  INACTIVE: 'Inactive',
  RETIRED: 'Retired',
}

/** Badge colours, from the logo where possible. */
export const STATE_BADGES: Record<VehicleState, string> = {
  AVAILABLE: 'bg-emerald-100 text-emerald-800',
  RESERVED: 'bg-brand-yellow/40 text-brand-navy',
  IN_USE: 'bg-brand-navy text-white',
  UNDER_MAINTENANCE: 'bg-brand-orange text-brand-navy',
  INACTIVE: 'bg-gray-200 text-gray-700',
  RETIRED: 'bg-gray-800 text-white',
}

/** A state change an operator makes by hand (SCRUM-51). */
export interface VehicleAction {
  label: string
  target: VehicleState
  /** A retired vehicle can never change state again, so retiring asks for confirmation first. */
  confirm?: boolean
}

const ACTIVATE: VehicleAction = { label: 'Activate', target: 'AVAILABLE' }
const DEACTIVATE: VehicleAction = { label: 'Deactivate', target: 'INACTIVE' }
const MAINTENANCE: VehicleAction = { label: 'Send to maintenance', target: 'UNDER_MAINTENANCE' }
const BACK_FROM_MAINTENANCE: VehicleAction = { label: 'Back in service', target: 'AVAILABLE' }
const RETIRE: VehicleAction = { label: 'Retire', target: 'RETIRED', confirm: true }

/**
 * The changes the vehicle lifecycle allows from the vehicle's state, as in the backend (VehicleService): only those
 * are offered. The backend still checks every change (e.g. an open maintenance ticket keeps a vehicle in
 * maintenance) and the page shows its reason when it refuses one. Reserved, in use and retired vehicles are changed
 * by bookings, trips and rentals, or not at all.
 */
export function vehicleActions(vehicle: Vehicle): VehicleAction[] {
  switch (vehicle.state) {
    case 'AVAILABLE':
      return [DEACTIVATE, MAINTENANCE]
    case 'RESERVED':
      return [MAINTENANCE]
    case 'INACTIVE':
      return [ACTIVATE, RETIRE]
    case 'UNDER_MAINTENANCE':
      return vehicle.repairable ? [BACK_FROM_MAINTENANCE] : [BACK_FROM_MAINTENANCE, RETIRE]
    default:
      return []
  }
}

/** In these states the vehicle keeps its hub, energy type and licence category (SCRUM-52, AC8). */
export const LOCKED_STATES: VehicleState[] = ['RESERVED', 'IN_USE']
