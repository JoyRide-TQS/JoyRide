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

/** POST /api/v1/company/trips: creates a pre-planned trip, SCHEDULED, without vehicle or driver. */
export function createCompanyTrip(trip: TripInput): Promise<CompanyTrip> {
  return api.post<CompanyTrip>('/api/v1/company/trips', trip)
}
