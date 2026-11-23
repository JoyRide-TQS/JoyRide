import { createFileRoute } from '@tanstack/react-router'
import { CheckoutPage } from '../../pages/tourist/CheckoutPage'
import { parseCheckoutSearch } from '../../services/cart'

/** Paying the payment started by Checkout, with Stripe's card form (SCRUM-62). */
export const Route = createFileRoute('/tourist/checkout/$paymentId')({
  validateSearch: parseCheckoutSearch,
  component: CheckoutPage,
})
