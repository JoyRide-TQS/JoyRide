import { createFileRoute } from '@tanstack/react-router'
import { CheckoutPage } from '../../pages/tourist/CheckoutPage'

/** The payment started by Checkout, waiting for the card (SCRUM-62). */
export const Route = createFileRoute('/tourist/checkout/$paymentId')({
  component: CheckoutPage,
})
