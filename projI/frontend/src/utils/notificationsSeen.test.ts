import { describe, expect, it, vi } from 'vitest'
import type { AppNotification } from '../types/notification'
import { markSeen, newestOf, onSeenChange, seenAt, unreadCount } from './notificationsSeen'

function at(createdAt: string): AppNotification {
  return { id: createdAt, type: 'SYSTEM_COMPONENT_DOWN', message: 'Down.', tripId: null, createdAt, read: false }
}

describe('notificationsSeen', () => {
  it('has seen nothing at first', () => {
    expect(seenAt('admin-1')).toBe(0)
  })

  it('remembers what each user has seen, never moving back', () => {
    markSeen('admin-1', 2000)
    markSeen('admin-1', 1000)
    markSeen('admin-2', 500)

    expect(seenAt('admin-1')).toBe(2000)
    expect(seenAt('admin-2')).toBe(500)
  })

  it('tells the listeners when the user sees more', () => {
    const listener = vi.fn()
    const stop = onSeenChange(listener)

    markSeen('admin-1', 1000)
    markSeen('admin-1', 1000)
    stop()
    markSeen('admin-1', 3000)

    expect(listener).toHaveBeenCalledTimes(1)
  })

  it('counts only the notifications newer than what was seen', () => {
    const notifications = [at('2026-12-01T09:00:00Z'), at('2026-12-01T10:00:00Z')]

    expect(unreadCount(notifications, Date.parse('2026-12-01T09:00:00Z'))).toBe(1)
    expect(unreadCount(notifications, 0)).toBe(2)
    expect(newestOf(notifications)).toBe(Date.parse('2026-12-01T10:00:00Z'))
    expect(newestOf([])).toBe(0)
  })
})
