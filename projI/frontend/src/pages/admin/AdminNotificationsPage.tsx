import { NotificationsPage } from '../tourist/NotificationsPage'

/** The admin's notifications, e.g. a component of the platform that went down (SCRUM-46). */
export function AdminNotificationsPage() {
  return (
    <NotificationsPage
      description="What happened to the platform, e.g. a component that went down."
      emptyText="If a component of the platform goes down, you'll be told here."
    />
  )
}
