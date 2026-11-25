import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { MessageCard } from '../../components/notifications/MessageCard'
import { Notice } from '../../components/operator/PageParts'
import { primaryButton } from '../../components/operator/ui'
import { CalendarIcon, ClockIcon, CloseIcon, MessageIcon, VehicleIcon } from '../../components/tourist/icons'
import { useNotifications } from '../../hooks/useNotifications'
import { apiErrorMessage } from '../../services/ApiError'
import { markNotificationRead, notificationKeys } from '../../services/notifications'
import type { AppNotification, NotificationType } from '../../types/notification'

const KINDS: Record<NotificationType, { title: string; icon: typeof CalendarIcon }> = {
  TRIP_RESCHEDULED: { title: 'Trip rescheduled', icon: CalendarIcon },
  TRIP_CANCELLED: { title: 'Trip cancelled', icon: CloseIcon },
  // SCRUM-57: the operator corrected when the trip actually started or ended
  TRIP_TIMES_CORRECTED: { title: 'Trip times corrected', icon: ClockIcon },
  // SCRUM-56: the trip's vehicle was taken out of service; the booking stays while another one is assigned
  TRIP_VEHICLE_WITHDRAWN: { title: 'Vehicle taken out of service', icon: VehicleIcon },
}

/**
 * What the platform told the tourist (SCRUM-55), newest first: a trip they booked was rescheduled (they may cancel
 * with a full refund) or cancelled (with the refund, if they paid online), its actual times were corrected (SCRUM-57),
 * or its vehicle was taken out of service and the operator will assign another (SCRUM-56). A rescheduled trip links
 * to its page. One is left to read until the tourist marks it as read or opens its trip (SCRUM-65).
 */
export function NotificationsPage() {
  const { query, notifications, unread, loaded } = useNotifications()
  const queryClient = useQueryClient()

  const read = useMutation({
    mutationFn: (id: string) => markNotificationRead(id),
    onSuccess: (_, id) => {
      queryClient.setQueryData<AppNotification[]>(notificationKeys.all, (current) =>
        current?.map((notification) => (notification.id === id ? { ...notification, read: true } : notification)),
      )
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: notificationKeys.all }),
  })

  return (
    <div className="mx-auto max-w-3xl px-6 py-10">
      <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Notifications</h1>
      <p className="mt-2 text-gray-600">
        Changes to the trips you booked.
        {loaded && notifications.length > 0 &&
          ` ${unread === 0 ? 'You have read them all.' : `${unread} left to read.`}`}
      </p>

      {read.isError && (
        <Notice tone="error" onDismiss={() => read.reset()}>
          {apiErrorMessage(read.error, 'Could not mark the notification as read. Check your connection.')}
        </Notice>
      )}

      <section aria-label="Your notifications" aria-busy={query.isFetching} className="mt-8">
        {query.isPending && (
          <ul aria-label="Loading notifications" className="space-y-3 motion-safe:animate-pulse">
            {[0, 1, 2].map((index) => (
              <li key={index} className="h-24 border border-gray-200 bg-gray-100" />
            ))}
          </ul>
        )}
        {query.isError && (
          <div role="alert" className="border border-red-300 bg-red-50 px-6 py-5 text-red-800">
            <p className="font-semibold">Could not load your notifications</p>
            <p className="mt-1 text-sm">
              {apiErrorMessage(query.error, 'Something went wrong. Check your connection.')}
            </p>
            <button
              type="button"
              onClick={() => void query.refetch()}
              className="clip-corners mt-4 bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85"
            >
              Try again
            </button>
          </div>
        )}
        {loaded && notifications.length === 0 && (
          <div className="flex flex-col items-center border border-dashed border-gray-300 px-6 py-16 text-center">
            <MessageIcon className="h-8 w-8 text-gray-400" />
            <p className="mt-4 text-lg font-semibold text-brand-navy">Nothing new</p>
            <p className="mt-1 text-sm text-gray-600">
              If a trip you booked is rescheduled or cancelled, you'll be told here.
            </p>
          </div>
        )}
        {notifications.length > 0 && (
          <ol className="space-y-8">
            {notifications.map((notification) => (
              <li key={notification.id}>
                <NotificationCard
                  notification={notification}
                  onRead={() => read.mutate(notification.id)}
                  pending={read.isPending && read.variables === notification.id}
                />
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  )
}

interface NotificationCardProps {
  notification: AppNotification
  /** The tourist marked it as read, or opened its trip */
  onRead: () => void
  /** Marking it as read is on its way */
  pending: boolean
}

function NotificationCard({ notification, onRead, pending }: NotificationCardProps) {
  const kind = KINDS[notification.type]
  return (
    <MessageCard
      title={kind.title}
      text={notification.message}
      createdAt={notification.createdAt}
      read={notification.read}
      onRead={onRead}
      pending={pending}
      icon={kind.icon}
    >
      {notification.type === 'TRIP_RESCHEDULED' && notification.tripId && (
        <Link
          to="/tourist/trips/$tripId"
          params={{ tripId: notification.tripId }}
          onClick={() => {
            if (!notification.read) onRead()
          }}
          className={`${primaryButton} px-3 py-1.5`}
        >
          See the trip
        </Link>
      )}
    </MessageCard>
  )
}
