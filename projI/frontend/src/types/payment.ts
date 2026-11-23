/** Where an online payment is (backend: PaymentStatus), e.g. PENDING (waiting for Stripe) or SUCCEEDED. */
export type PaymentStatus = string

/** An online payment the tourist started (backend: PaymentResponse). */
export interface Payment {
  id: string
  amount: number
  status: PaymentStatus
  /** What Stripe's card form needs to let the tourist pay it */
  clientSecret: string
}

/** A booking a payment pays (backend: PaymentDetailsResponse.PaidBooking). */
export interface PaidBooking {
  id: string
  status: string
  /** The booking code, given when the payment confirms the booking; null before */
  code: string | null
  tripTitle: string
  startTime: string
  price: number
}

/**
 * One of the tourist's payments (backend: PaymentDetailsResponse). PENDING until Stripe reports the result: SUCCEEDED
 * (bookings confirmed), FAILED (card declined, can be tried again) or REFUNDED (paid after the hold expired, BR15).
 */
export interface PaymentDetails {
  id: string
  amount: number
  status: PaymentStatus
  bookings: PaidBooking[]
}
