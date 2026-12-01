import { createFileRoute } from '@tanstack/react-router'
import { AdminNotificationsPage } from '../../pages/admin/AdminNotificationsPage'

/** The admin's notifications, e.g. a component of the platform that went down (SCRUM-46). */
export const Route = createFileRoute('/admin/notifications')({
  component: AdminNotificationsPage,
})
