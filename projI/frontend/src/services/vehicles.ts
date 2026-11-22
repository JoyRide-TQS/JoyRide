import type { Vehicle, VehicleInput, VehicleState, VehicleUpdateInput } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the operator's fleet, for TanStack Query. */
export const vehicleKeys = {
  all: ['vehicles'] as const,
}

/** GET /api/v1/vehicles: the fleet of the operator's company, sorted by code, with each vehicle's state (SCRUM-51). */
export function listVehicles(signal?: AbortSignal): Promise<Vehicle[]> {
  return api.get<Vehicle[]>('/api/v1/vehicles', signal)
}

/**
 * PUT /api/v1/vehicles/{id}/state: changes the state of a vehicle. The backend checks the vehicle lifecycle and
 * answers a change it does not allow with a 422 and the reason.
 */
export function changeVehicleState(id: string, state: VehicleState): Promise<Vehicle> {
  return api.put<Vehicle>(`/api/v1/vehicles/${encodeURIComponent(id)}/state`, { state })
}

/**
 * POST /api/v1/vehicles: registers a vehicle in the operator's company; it starts INACTIVE (SCRUM-52). The backend
 * answers a code already in use with a 409, and a full hub with a 422.
 */
export function registerVehicle(vehicle: VehicleInput): Promise<Vehicle> {
  return api.post<Vehicle>('/api/v1/vehicles', vehicle)
}

/**
 * PUT /api/v1/vehicles/{id}: edits a vehicle of the operator's company (SCRUM-52). The backend answers a change it
 * does not allow (reserved or in use, retired, a scheduled trip that no longer fits) with a 422 and the reason.
 */
export function updateVehicle(id: string, vehicle: VehicleUpdateInput): Promise<Vehicle> {
  return api.put<Vehicle>(`/api/v1/vehicles/${encodeURIComponent(id)}`, vehicle)
}
