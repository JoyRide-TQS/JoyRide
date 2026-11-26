import type { AppNotification } from '../types/notification'
import { api } from './apiClient'

/** Query keys of the logged-in user's notifications, for TanStack Query. */
export const notificationKeys = {
  all: ['notifications'] as const,
}

/** GET /api/v1/notifications: the logged-in user's notifications, newest first (SCRUM-55). */
export function listNotifications(signal?: AbortSignal): Promise<AppNotification[]> {
  return api.get<AppNotification[]>('/api/v1/notifications', signal)
}

/** PUT /api/v1/notifications/{id}/read: the logged-in user has read it (SCRUM-65). */
export function markNotificationRead(id: string): Promise<void> {
  return api.put<void>(`/api/v1/notifications/${encodeURIComponent(id)}/read`)
}
