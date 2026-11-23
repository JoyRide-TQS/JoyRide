import type { CompanyTrip, TripInput } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the operator's trips, for TanStack Query. */
export const companyTripKeys = {
  all: ['company-trips'] as const,
  detail: (id: string) => ['company-trips', 'detail', id] as const,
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

/** POST /api/v1/company/trips: creates a pre-planned trip, SCHEDULED, without vehicle or driver. */
export function createCompanyTrip(trip: TripInput): Promise<CompanyTrip> {
  return api.post<CompanyTrip>('/api/v1/company/trips', trip)
}
