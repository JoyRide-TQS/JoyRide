import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { AdminPageHeader } from '../../components/admin/AdminPageHeader'
import { EmptyState, LoadError } from '../../components/shared/PageParts'
import { secondaryButton } from '../../components/shared/ui'
import { BellIcon } from '../../components/shared/icons'
import { useAuth } from '../../hooks/useAuth'
import { listNotifications, notificationKeys } from '../../services/notifications'
import type { AppNotification } from '../../types/notification'
import { markSeen, newestOf, seenAt } from '../../utils/notificationsSeen'
import { formatDay, formatTime } from '../../utils/tripFormat'

/**
 * The admin's notifications (SCRUM-46), newest first: today, the components of the platform that went down. Opening
 * the page marks them as seen (the count in the admin navigation goes back to 0); the ones that were new are marked
 * "New" until the admin leaves.
 */
export function AdminNotificationsPage() {
  const { user } = useAuth()
  // What counted as new when the page opened; kept while it stays open, so the "New" marks do not vanish at once
  const [seenWhenOpened] = useState(() => (user ? seenAt(user.id) : 0))
  const notifications = useQuery({
    queryKey: notificationKeys.all,
    queryFn: ({ signal }) => listNotifications(signal),
    refetchInterval: 60_000,
  })

  useEffect(() => {
    if (user && notifications.data) markSeen(user.id, newestOf(notifications.data))
  }, [user, notifications.data])

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <AdminPageHeader
        title="Notifications"
        description="What happened to the platform, e.g. a component that went down. The newest first."
      >
        <button
          type="button"
          className={secondaryButton}
          onClick={() => void notifications.refetch()}
          disabled={notifications.isFetching}
        >
          {notifications.isFetching ? 'Checking…' : 'Refresh'}
        </button>
      </AdminPageHeader>

      <section aria-label="Your notifications" aria-busy={notifications.isFetching} className="mt-8">
        {notifications.isPending && <p className="text-sm text-gray-600">Loading your notifications…</p>}
        {notifications.isError && (
          <LoadError
            title="Could not load your notifications"
            error={notifications.error}
            onRetry={() => void notifications.refetch()}
          />
        )}
        {notifications.data && notifications.data.length === 0 && (
          <EmptyState
            title="No notifications"
            text="When a component of the platform goes down, every admin is told here."
          />
        )}
        {notifications.data && notifications.data.length > 0 && (
          <ol className="max-w-4xl space-y-3">
            {notifications.data.map((notification) => (
              <li key={notification.id}>
                <NotificationCard
                  notification={notification}
                  isNew={Date.parse(notification.createdAt) > seenWhenOpened}
                />
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  )
}

const TITLES: Partial<Record<AppNotification['type'], string>> = {
  SYSTEM_COMPONENT_DOWN: 'Component down',
}

function NotificationCard({ notification, isNew }: { notification: AppNotification; isNew: boolean }) {
  return (
    <article className="flex gap-4 border border-gray-200 bg-white p-5">
      <span aria-hidden="true" className="flex h-10 w-10 shrink-0 items-center justify-center bg-red-100 text-red-700">
        <BellIcon className="h-5 w-5" />
      </span>
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-baseline justify-between gap-x-4">
          <h2 className="flex items-center gap-2 font-semibold text-brand-navy">
            {TITLES[notification.type] ?? 'Notification'}
            {isNew && <span className="bg-brand-yellow/40 px-2 py-0.5 text-xs font-semibold text-brand-navy">New</span>}
          </h2>
          <time dateTime={notification.createdAt} className="text-xs text-gray-500">
            {formatDay(notification.createdAt)} · {formatTime(notification.createdAt)}
          </time>
        </div>
        <p className="mt-1 text-sm text-gray-700">{notification.message}</p>
        {notification.type === 'SYSTEM_COMPONENT_DOWN' && (
          <Link
            to="/admin/health"
            className="mt-2 inline-block text-sm font-medium text-brand-navy underline underline-offset-2 hover:text-brand-orange-dark focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
          >
            See the system health
          </Link>
        )}
      </div>
    </article>
  )
}
