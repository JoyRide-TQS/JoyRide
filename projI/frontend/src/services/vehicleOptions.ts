import type { VehicleOption } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the vehicle form's choices, for TanStack Query. */
export const vehicleOptionKeys = {
  types: ['vehicle-options', 'types'] as const,
  energyTypes: ['vehicle-options', 'energy-types'] as const,
  licenceCategories: ['vehicle-options', 'licence-categories'] as const,
}

/** GET /api/v1/vehicle-types: the vehicle types of the platform, with their labels (SCRUM-52). */
export function listVehicleTypes(signal?: AbortSignal): Promise<VehicleOption[]> {
  return api.get<VehicleOption[]>('/api/v1/vehicle-types', signal)
}

/** GET /api/v1/energy-types: what can power a vehicle, with the labels (SCRUM-52). */
export function listEnergyTypes(signal?: AbortSignal): Promise<VehicleOption[]> {
  return api.get<VehicleOption[]>('/api/v1/energy-types', signal)
}

/** GET /api/v1/licence-categories: the licences a vehicle can require, in the licence classes' order (SCRUM-52). */
export function listLicenceCategories(signal?: AbortSignal): Promise<VehicleOption[]> {
  return api.get<VehicleOption[]>('/api/v1/licence-categories', signal)
}
