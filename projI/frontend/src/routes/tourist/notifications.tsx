import { createFileRoute } from '@tanstack/react-router'
import { NotificationsPage } from '../../pages/tourist/NotificationsPage'

/** The tourist's notifications: changes to the trips they booked (SCRUM-55). */
export const Route = createFileRoute('/tourist/notifications')({
  component: NotificationsPage,
})
