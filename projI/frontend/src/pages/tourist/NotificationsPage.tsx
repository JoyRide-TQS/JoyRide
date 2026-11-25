import { useQuery } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { BellIcon, CalendarIcon, ClockIcon, CloseIcon, VehicleIcon } from '../../components/tourist/icons'
import { apiErrorMessage } from '../../services/ApiError'
import { listNotifications, notificationKeys } from '../../services/notifications'
import type { AppNotification, NotificationType } from '../../types/notification'
import { formatDay, formatTime } from '../../utils/tripFormat'

const KINDS: Record<NotificationType, { title: string; icon: typeof CalendarIcon; colours: string }> = {
  TRIP_RESCHEDULED: { title: 'Trip rescheduled', icon: CalendarIcon, colours: 'bg-brand-yellow/30 text-brand-navy' },
  TRIP_CANCELLED: { title: 'Trip cancelled', icon: CloseIcon, colours: 'bg-red-100 text-red-700' },
  // SCRUM-57: the operator corrected when the trip actually started or ended
  TRIP_TIMES_CORRECTED: { title: 'Trip times corrected', icon: ClockIcon, colours: 'bg-gray-100 text-brand-navy' },
  // SCRUM-56: the trip's vehicle was taken out of service; the booking stays while another one is assigned
  TRIP_VEHICLE_WITHDRAWN: {
    title: 'Vehicle taken out of service',
    icon: VehicleIcon,
    colours: 'bg-brand-orange/20 text-brand-navy',
  },
  // SCRUM-46: shown to admins; the System Health page says more
  SYSTEM_COMPONENT_DOWN: { title: 'Component down', icon: BellIcon, colours: 'bg-red-100 text-red-700' },
}

/**
 * What the platform told the tourist (SCRUM-55), newest first: a trip they booked was rescheduled (they may cancel
 * with a full refund) or cancelled (with the refund, if they paid online), its actual times were corrected (SCRUM-57),
 * or its vehicle was taken out of service and the operator will assign another (SCRUM-56). A rescheduled trip links
 * to its page. Admins see theirs here too (SCRUM-46): a component of the platform that went down, linked to the System
 * Health page.
 */
export function NotificationsPage({
  description = 'Changes to the trips you booked.',
  emptyText = "If a trip you booked is rescheduled or cancelled, you'll be told here.",
}: {
  description?: string
  emptyText?: string
}) {
  const notifications = useQuery({
    queryKey: notificationKeys.all,
    queryFn: ({ signal }) => listNotifications(signal),
    // New ones arrive when an operator changes a trip: check again now and then while the page is open
    refetchInterval: 60_000,
  })

  return (
    <div className="mx-auto max-w-3xl px-6 py-10">
      <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Notifications</h1>
      <p className="mt-2 text-gray-600">{description}</p>

      <section aria-label="Your notifications" aria-busy={notifications.isFetching} className="mt-8">
        {notifications.isPending && (
          <ul aria-label="Loading notifications" className="space-y-3 motion-safe:animate-pulse">
            {[0, 1, 2].map((index) => (
              <li key={index} className="h-24 border border-gray-200 bg-gray-100" />
            ))}
          </ul>
        )}
        {notifications.isError && (
          <div role="alert" className="border border-red-300 bg-red-50 px-6 py-5 text-red-800">
            <p className="font-semibold">Could not load your notifications</p>
            <p className="mt-1 text-sm">
              {apiErrorMessage(notifications.error, 'Something went wrong. Check your connection.')}
            </p>
            <button
              type="button"
              onClick={() => void notifications.refetch()}
              className="clip-corners mt-4 bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85"
            >
              Try again
            </button>
          </div>
        )}
        {notifications.data && notifications.data.length === 0 && (
          <div className="flex flex-col items-center border border-dashed border-gray-300 px-6 py-16 text-center">
            <BellIcon className="h-8 w-8 text-gray-400" />
            <p className="mt-4 text-lg font-semibold text-brand-navy">Nothing new</p>
            <p className="mt-1 text-sm text-gray-600">{emptyText}</p>
          </div>
        )}
        {notifications.data && notifications.data.length > 0 && (
          <ol className="space-y-3">
            {notifications.data.map((notification) => (
              <li key={notification.id}>
                <NotificationCard notification={notification} />
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  )
}

function NotificationCard({ notification }: { notification: AppNotification }) {
  const kind = KINDS[notification.type]
  const Icon = kind.icon
  return (
    <article className="flex gap-4 border border-gray-200 bg-white p-5">
      <span aria-hidden="true" className={`flex h-10 w-10 shrink-0 items-center justify-center ${kind.colours}`}>
        <Icon className="h-5 w-5" />
      </span>
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-baseline justify-between gap-x-4">
          <h2 className="font-semibold text-brand-navy">{kind.title}</h2>
          <time dateTime={notification.createdAt} className="text-xs text-gray-500">
            {formatDay(notification.createdAt)} · {formatTime(notification.createdAt)}
          </time>
        </div>
        <p className="mt-1 text-sm text-gray-700">{notification.message}</p>
        {notification.type === 'TRIP_RESCHEDULED' && notification.tripId && (
          <Link
            to="/tourist/trips/$tripId"
            params={{ tripId: notification.tripId }}
            className="mt-2 inline-block text-sm font-medium text-brand-navy underline underline-offset-2 hover:text-brand-orange"
          >
            See the trip
          </Link>
        )}
        {notification.type === 'SYSTEM_COMPONENT_DOWN' && (
          <Link
            to="/admin/health"
            className="mt-2 inline-block text-sm font-medium text-brand-navy underline underline-offset-2 hover:text-brand-orange"
          >
            See the system health
          </Link>
        )}
      </div>
    </article>
  )
}
