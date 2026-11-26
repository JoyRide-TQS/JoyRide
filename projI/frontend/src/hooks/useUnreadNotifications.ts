import { useCallback, useSyncExternalStore } from 'react'
import { useQuery } from '@tanstack/react-query'
import { listNotifications, notificationKeys } from '../services/notifications'
import { onSeenChange, seenAt, unreadCount } from '../utils/notificationsSeen'

/** New notifications arrive when something happens (e.g. a component goes down): check again now and then. */
const REFRESH_MS = 60_000

/**
 * How many of the user's notifications are newer than the last time they opened them (notificationsSeen), from
 * GET /api/v1/notifications. 0 while they load or when they cannot be loaded.
 */
export function useUnreadNotifications(userId: string | undefined): number {
  const notifications = useQuery({
    queryKey: notificationKeys.all,
    queryFn: ({ signal }) => listNotifications(signal),
    refetchInterval: REFRESH_MS,
    enabled: userId !== undefined,
  })
  const getSeen = useCallback(() => (userId ? seenAt(userId) : 0), [userId])
  const seen = useSyncExternalStore(onSeenChange, getSeen)
  return notifications.data ? unreadCount(notifications.data, seen) : 0
}
