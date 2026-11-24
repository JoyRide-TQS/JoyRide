import type { Cancellation } from '../types/cancellation'
import { api } from './apiClient'

/**
 * POST /api/v1/bookings/{id}/cancellation: cancels the tourist's booking, of a single trip or one trip of an
 * itinerary (SCRUM-61). An unpaid one is not refunded and its seats are released; the booking is kept as CANCELLED.
 */
export function cancelBooking(id: string): Promise<Cancellation> {
  return api.post<Cancellation>(`/api/v1/bookings/${encodeURIComponent(id)}/cancellation`)
}

/** POST /api/v1/itineraries/{id}/cancellation: cancels every trip of the tourist's itinerary not cancelled yet. */
export function cancelItinerary(id: string): Promise<Cancellation> {
  return api.post<Cancellation>(`/api/v1/itineraries/${encodeURIComponent(id)}/cancellation`)
}
