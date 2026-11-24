import type { Itinerary } from '../types/itinerary'
import { api } from './apiClient'
import { ApiError } from './ApiError'

const ITINERARIES = '/api/v1/itineraries'
const DRAFT = `${ITINERARIES}/draft`

/** Query keys of the itineraries, for TanStack Query. */
export const itineraryKeys = {
  draft: ['itineraries', 'draft'] as const,
}

/** GET /api/v1/itineraries/draft: the itinerary the tourist is building (SCRUM-60), or null when there is none. */
export async function getDraft(signal?: AbortSignal): Promise<Itinerary | null> {
  try {
    return await api.get<Itinerary>(DRAFT, signal)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      return null
    }
    throw error
  }
}

/** POST /api/v1/itineraries: starts the tourist's draft for a group of seats (one draft at a time). */
export function startItinerary(seats: number): Promise<Itinerary> {
  return api.post<Itinerary>(ITINERARIES, { seats })
}

/** PATCH /api/v1/itineraries/draft: the new group must fit every trip (BR11, BR33). */
export function changeItinerarySeats(seats: number): Promise<Itinerary> {
  return api.patch<Itinerary>(DRAFT, { seats })
}

/** DELETE /api/v1/itineraries/draft */
export function discardItinerary(): Promise<void> {
  return api.delete(DRAFT)
}

/** POST /api/v1/itineraries/draft/trips: refused (ApiError with the reason) when a rule says no (BR11–BR13, BR33). */
export function addItineraryTrip(tripId: string): Promise<Itinerary> {
  return api.post<Itinerary>(`${DRAFT}/trips`, { tripId })
}

/** PUT /api/v1/itineraries/draft/trips/{tripId}: puts the substitute in place of the trip, in one step. */
export function substituteItineraryTrip(tripId: string, substituteId: string): Promise<Itinerary> {
  return api.put<Itinerary>(`${DRAFT}/trips/${encodeURIComponent(tripId)}`, { tripId: substituteId })
}

/** DELETE /api/v1/itineraries/draft/trips/{tripId} */
export function removeItineraryTrip(tripId: string): Promise<Itinerary> {
  return api.delete<Itinerary>(`${DRAFT}/trips/${encodeURIComponent(tripId)}`)
}

/** POST /api/v1/itineraries/draft/bookings: books every trip for the group, or none (BR14). */
export function bookItinerary(): Promise<Itinerary> {
  return api.post<Itinerary>(`${DRAFT}/bookings`)
}
