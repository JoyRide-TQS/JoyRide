import type { BookingDetails } from '../types/booking'
import type { Payment, PaymentDetails } from '../types/payment'
import { api } from './apiClient'

/** Query keys of the cart and of payments, for TanStack Query. */
export const cartKeys = {
  all: ['cart'] as const,
}

export const paymentKeys = {
  /** The payment as Checkout started it, with its clientSecret (kept only in memory, never fetched) */
  one: (id: string) => ['payments', id] as const,
  /** The payment as the API answers it now: its state and bookings */
  details: (id: string) => ['payments', id, 'details'] as const,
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

/** GET /api/v1/payments/{id}: the tourist's payment, its state and the bookings it pays. */
export function getPayment(id: string, signal?: AbortSignal): Promise<PaymentDetails> {
  return api.get<PaymentDetails>(`/api/v1/payments/${encodeURIComponent(id)}`, signal)
}

/**
 * The checkout page's URL: Stripe sends the tourist back to it with ?redirect_status=... after a payment step on
 * another page (e.g. 3-D Secure). Anything else in the URL is ignored.
 */
export function parseCheckoutSearch(search: Record<string, unknown>): { redirect_status?: string } {
  return typeof search.redirect_status === 'string' ? { redirect_status: search.redirect_status } : {}
}
