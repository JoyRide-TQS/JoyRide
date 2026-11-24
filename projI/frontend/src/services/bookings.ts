import type { Booking } from '../types/booking'
import { api } from './apiClient'

/**
 * POST /api/v1/bookings: books seats on a trip for the logged-in tourist (SCRUM-59). The booking is unpaid
 * (PENDING_PAYMENT) and holds its seats for 15 minutes. A refused booking is an ApiError whose detail says why.
 */
export function bookSeats(tripId: string, seats: number): Promise<Booking> {
  return api.post<Booking>('/api/v1/bookings', { tripId, seats })
}
