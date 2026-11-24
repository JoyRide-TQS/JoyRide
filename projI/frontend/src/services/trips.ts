import type { TripDetails, TripFilterOptions, TripSearchFilters, TripSearchResult } from '../types/trip'
import { api } from './apiClient'

/** Query keys of the trip search, for TanStack Query. */
export const tripKeys = {
  all: ['trips'] as const,
  search: (filters: TripSearchFilters) => ['trips', 'search', filters] as const,
  detail: (id: string) => ['trips', 'detail', id] as const,
  filterOptions: ['trips', 'filter-options'] as const,
}

/** GET /api/v1/trips: the trips that can still be booked matching the filters, soonest first (SCRUM-58). */
export function searchTrips(filters: TripSearchFilters, signal?: AbortSignal): Promise<TripSearchResult[]> {
  const params = new URLSearchParams()
  for (const [name, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') {
      params.set(name, value)
    }
  }
  const query = params.toString()
  return api.get<TripSearchResult[]>(`/api/v1/trips${query ? `?${query}` : ''}`, signal)
}

/** GET /api/v1/trips/{id}: one trip, for its booking page (SCRUM-59), whatever its state (see bookable). */
export function getTrip(id: string, signal?: AbortSignal): Promise<TripDetails> {
  return api.get<TripDetails>(`/api/v1/trips/${encodeURIComponent(id)}`, signal)
}

/** GET /api/v1/trips/filter-options: every departure point, company and vehicle type, with or without trips. */
export function getTripFilterOptions(signal?: AbortSignal): Promise<TripFilterOptions> {
  return api.get<TripFilterOptions>('/api/v1/trips/filter-options', signal)
}

/**
 * The search page's URL: the filters, and whether the tourist is picking a trip for their itinerary (SCRUM-60):
 * `adding` one, or one to put in place of the trip `replace` (AC10). These are not filters: never sent to the API.
 */
export interface TripSearchPageParams extends TripSearchFilters {
  adding?: boolean
  replace?: string
}

/** Reads the search page's URL: the filters (see parseTripSearch) and the itinerary picking mode, if any. */
export function parseTripSearchPage(search: Record<string, unknown>): TripSearchPageParams {
  const adding = search.adding === true || search.adding === 'true' ? true : undefined
  return { ...parseTripSearch(search), adding, replace: text(search.replace) }
}

function text(value: unknown): string | undefined {
  return typeof value === 'string' && value.trim() !== '' ? value : undefined
}

/**
 * Reads the filters from the page's URL (e.g. /tourist?date=2026-12-02&vehicleType=TUKTUK); unknown parameters and
 * empty values are dropped. The values are not checked here: the API answers a malformed one (e.g. a company id
 * that is not a UUID, or an unknown vehicle type) with a 400 and a message, shown on the page (AC4).
 */
export function parseTripSearch(search: Record<string, unknown>): TripSearchFilters {
  return {
    date: text(search.date),
    companyId: text(search.companyId),
    vehicleType: text(search.vehicleType),
    departurePoint: text(search.departurePoint),
  }
}
