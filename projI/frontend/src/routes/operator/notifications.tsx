import { createFileRoute } from '@tanstack/react-router'
import { NotificationsPage } from '../../pages/operator/NotificationsPage'

/** The operator's notifications: the problems reported with the company's vehicles (SCRUM-65). */
export const Route = createFileRoute('/operator/notifications')({
  component: NotificationsPage,
})
