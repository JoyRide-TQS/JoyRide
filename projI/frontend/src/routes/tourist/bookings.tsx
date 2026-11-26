import { createFileRoute } from '@tanstack/react-router'
import { MyBookingsPage } from '../../pages/tourist/MyBookingsPage'

/** The tourist's dashboard: their paid bookings, payments and refunds (SCRUM-68). */
export const Route = createFileRoute('/tourist/bookings')({
  component: MyBookingsPage,
})
