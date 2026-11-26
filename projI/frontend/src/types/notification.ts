/** What a notification is about (backend: NotificationType). */
export type NotificationType =
  | 'TRIP_RESCHEDULED'
  | 'TRIP_CANCELLED'
  | 'TRIP_TIMES_CORRECTED'
  | 'TRIP_VEHICLE_WITHDRAWN'
  // SCRUM-46: sent to every admin
  | 'SYSTEM_COMPONENT_DOWN'

/** A notification of the logged-in user, as returned by GET /api/v1/notifications (backend: NotificationResponse). */
export interface AppNotification {
  id: string
  type: NotificationType
  message: string
  /** The trip it is about, if any */
  tripId: string | null
  /** An instant, ISO 8601 */
  createdAt: string
  /** Whether the user has read it */
  read: boolean
}
