import type { EnergyType, LicenceCategory, VehicleState } from '../types/operator'
import type { VehicleType } from '../types/trip'

/** The vehicle types of the platform (backend: VehicleCategory). */
export const VEHICLE_TYPES: VehicleType[] = ['MOLICEIRO', 'TUKTUK', 'KART', 'TOURIST_TRAIN']

export const ENERGY_TYPES: EnergyType[] = ['ELECTRIC', 'DIESEL', 'PETROL', 'HYBRID']

export const ENERGY_LABELS: Record<EnergyType, string> = {
  ELECTRIC: 'Electric',
  DIESEL: 'Diesel',
  PETROL: 'Petrol',
  HYBRID: 'Hybrid',
}

/** The platform's licence categories, in the order of the Portuguese licence classes, plus the boat licence. */
export const LICENCE_CATEGORIES: LicenceCategory[] = ['AM', 'A1', 'A2', 'A', 'B', 'C', 'D', 'BOAT']

/** What each licence category lets a driver drive, for the form's choices. */
export const LICENCE_LABELS: Record<LicenceCategory, string> = {
  AM: 'AM – mopeds',
  A1: 'A1 – light motorcycles',
  A2: 'A2 – medium motorcycles',
  A: 'A – motorcycles',
  B: 'B – cars',
  C: 'C – heavy goods vehicles',
  D: 'D – passenger vehicles (buses)',
  BOAT: 'Boat licence',
}

/** In these states the vehicle keeps its hub, type, energy type and licence category (SCRUM-52, AC8). */
export const LOCKED_STATES: VehicleState[] = ['RESERVED', 'IN_USE']
