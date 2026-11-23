import type { CompanyTrip, Driver, TripAssignmentInput, TripInput, TripTimesInput, Vehicle } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the operator's trips, for TanStack Query. */
export const companyTripKeys = {
  all: ['company-trips'] as const,
  detail: (id: string) => ['company-trips', 'detail', id] as const,
  assignableVehicles: (id: string, driverId?: string) =>
    ['company-trips', 'assignable-vehicles', id, driverId ?? null] as const,
  assignableDrivers: (id: string, vehicleId?: string) =>
    ['company-trips', 'assignable-drivers', id, vehicleId ?? null] as const,
}

/** GET /api/v1/company/trips: the trips of the operator's company, soonest first (SCRUM-54). */
export function listCompanyTrips(signal?: AbortSignal): Promise<CompanyTrip[]> {
  return api.get<CompanyTrip[]>('/api/v1/company/trips', signal)
}

/** GET /api/v1/company/trips/{id}: one trip of the operator's company (403 for another company's, 404 for none). */
export function getCompanyTrip(id: string, signal?: AbortSignal): Promise<CompanyTrip> {
  return api.get<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}`, signal)
}

/**
 * PUT /api/v1/company/trips/{id}: changes a scheduled trip (SCRUM-55). A new schedule notifies the tourists who booked
 * it, who may then cancel with a full refund.
 */
export function updateCompanyTrip(id: string, trip: TripInput): Promise<CompanyTrip> {
  return api.put<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}`, trip)
}

/**
 * PUT /api/v1/company/trips/{id}/state: cancels a scheduled trip (SCRUM-55). Its bookings are cancelled (those paid
 * online refunded in full) and their tourists notified.
 */
export function cancelCompanyTrip(id: string): Promise<CompanyTrip> {
  return api.put<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}/state`, { state: 'CANCELLED' })
}

/**
 * PUT /api/v1/company/trips/{id}/state with IN_PROGRESS: starts a scheduled trip that has a vehicle and a driver at
 * this instant, now or in the past, not before its scheduled start (SCRUM-57). Its vehicle is then in use.
 */
export function startCompanyTrip(id: string, at: string): Promise<CompanyTrip> {
  return api.put<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}/state`, { state: 'IN_PROGRESS', at })
}

/**
 * PUT /api/v1/company/trips/{id}/state with COMPLETED: ends a trip in progress at this instant, now or in the past,
 * after its actual start (SCRUM-57). Its vehicle and driver are free again.
 */
export function endCompanyTrip(id: string, at: string): Promise<CompanyTrip> {
  return api.put<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}/state`, { state: 'COMPLETED', at })
}

/**
 * PUT /api/v1/company/trips/{id}/actual-times: corrects the actual start of a trip in progress, or the start and end of
 * one that ended less than 24 hours ago (SCRUM-57). The tourists who booked it are notified.
 */
export function correctCompanyTripTimes(id: string, times: TripTimesInput): Promise<CompanyTrip> {
  return api.put<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}/actual-times`, times)
}

/**
 * PUT /api/v1/company/trips/{id}/assignment: assigns or replaces the vehicle, the driver or both of a scheduled trip
 * (SCRUM-56). The vehicle becomes RESERVED; a replaced one is AVAILABLE again unless it has other scheduled trips.
 */
export function assignCompanyTrip(id: string, assignment: TripAssignmentInput): Promise<CompanyTrip> {
  return api.put<CompanyTrip>(`/api/v1/company/trips/${encodeURIComponent(id)}/assignment`, assignment)
}

/**
 * GET /api/v1/company/trips/{id}/assignable-vehicles: the company's vehicles that fit the trip, by code; with a driver,
 * only those they can drive (by default the trip's driver).
 */
export function listAssignableVehicles(id: string, driverId?: string, signal?: AbortSignal): Promise<Vehicle[]> {
  const query = driverId ? `?driverId=${encodeURIComponent(driverId)}` : ''
  return api.get<Vehicle[]>(`/api/v1/company/trips/${encodeURIComponent(id)}/assignable-vehicles${query}`, signal)
}

/**
 * GET /api/v1/company/trips/{id}/assignable-drivers: the company's drivers that fit the trip; with a vehicle, only those
 * who can drive it (by default the trip's vehicle).
 */
export function listAssignableDrivers(id: string, vehicleId?: string, signal?: AbortSignal): Promise<Driver[]> {
  const query = vehicleId ? `?vehicleId=${encodeURIComponent(vehicleId)}` : ''
  return api.get<Driver[]>(`/api/v1/company/trips/${encodeURIComponent(id)}/assignable-drivers${query}`, signal)
}

/** POST /api/v1/company/trips: creates a pre-planned trip, SCHEDULED, without vehicle or driver. */
export function createCompanyTrip(trip: TripInput): Promise<CompanyTrip> {
  return api.post<CompanyTrip>('/api/v1/company/trips', trip)
}
