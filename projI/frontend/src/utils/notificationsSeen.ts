import type { AppNotification } from '../types/notification'

/**
 * When the user last opened their notifications, kept in this browser: the notifications have no "read" state in the
 * backend yet, so "unread" means newer than that. Kept per user, so two accounts on one browser do not share it.
 */
const EVENT = 'joyride:notifications-seen'

function keyOf(userId: string): string {
  return `joyride.notificationsSeenAt.${userId}`
}

/** When the user last saw their notifications, in milliseconds since 1970; 0 when never. */
export function seenAt(userId: string): number {
  try {
    return Number(localStorage.getItem(keyOf(userId))) || 0
  } catch {
    // Storage refused (e.g. private mode): every notification counts as unread
    return 0
  }
}

/** The user has seen every notification up to this instant; never moves back. */
export function markSeen(userId: string, at: number): void {
  if (at <= seenAt(userId)) return
  try {
    localStorage.setItem(keyOf(userId), String(at))
  } catch {
    return
  }
  window.dispatchEvent(new Event(EVENT))
}

/** Calls back when the seen instant changes, in this tab or another. */
export function onSeenChange(callback: () => void): () => void {
  window.addEventListener(EVENT, callback)
  window.addEventListener('storage', callback)
  return () => {
    window.removeEventListener(EVENT, callback)
    window.removeEventListener('storage', callback)
  }
}

/** How many of these notifications are newer than the seen instant. */
export function unreadCount(notifications: AppNotification[], seen: number): number {
  return notifications.filter((notification) => Date.parse(notification.createdAt) > seen).length
}

/** The newest of these notifications, in milliseconds; 0 when there are none. */
export function newestOf(notifications: AppNotification[]): number {
  return notifications.reduce((newest, notification) => Math.max(newest, Date.parse(notification.createdAt)), 0)
}
