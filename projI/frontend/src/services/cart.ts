import type { BookingDetails } from '../types/booking'
import type { Payment } from '../types/payment'
import { api } from './apiClient'

/** Query keys of the cart and of payments, for TanStack Query. */
export const cartKeys = {
  all: ['cart'] as const,
}

export const paymentKeys = {
  one: (id: string) => ['payments', id] as const,
}

/**
 * GET /api/v1/bookings?status=PENDING_PAYMENT: the cart, i.e. the tourist's unpaid bookings still within their
 * 15 minutes to pay (BR15), newest first, each with its trip and the itinerary it was booked with (SCRUM-62).
 */
export function getCart(signal?: AbortSignal): Promise<BookingDetails[]> {
  return api.get<BookingDetails[]>('/api/v1/bookings?status=PENDING_PAYMENT', signal)
}

/**
 * POST /api/v1/payments: starts one payment for these bookings (an itinerary always with all its trips, BR25). The
 * card form (Stripe) completes it with the payment's clientSecret; nothing is charged before that. The method is
 * CARD until the payment page lets the tourist choose.
 */
export function payCart(bookingIds: string[]): Promise<Payment> {
  return api.post<Payment>('/api/v1/payments', { method: 'CARD', bookingIds })
}
