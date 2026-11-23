import { createFileRoute } from '@tanstack/react-router'
import { CartPage } from '../../pages/tourist/CartPage'

/** The tourist's unpaid bookings and Checkout (SCRUM-62). */
export const Route = createFileRoute('/tourist/cart')({
  component: CartPage,
})
