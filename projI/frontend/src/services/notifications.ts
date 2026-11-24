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
