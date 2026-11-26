import { useQuery } from '@tanstack/react-query'
import { listNotifications, notificationKeys } from '../services/notifications'
import { useAuth } from './useAuth'

/** Checked again this often, so a new one (an operator changed a trip) shows up without reloading the page. */
const REFRESH_MS = 30_000

/**
 * The logged-in tourist's notifications (SCRUM-55), newest first, and how many they have left to read. Not loaded for
 * other roles.
 */
export function useNotifications() {
  const { hasRole } = useAuth()
  const query = useQuery({
    queryKey: notificationKeys.all,
    queryFn: ({ signal }) => listNotifications(signal),
    enabled: hasRole('TOURIST'),
    refetchInterval: REFRESH_MS,
  })
  const notifications = query.data ?? []
  return {
    query,
    notifications,
    unread: notifications.filter((notification) => !notification.read).length,
    loaded: query.isSuccess,
  }
}
