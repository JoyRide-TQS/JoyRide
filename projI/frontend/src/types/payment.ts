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
