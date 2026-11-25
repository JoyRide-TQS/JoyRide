import type { ReactNode } from 'react'
import { formatDay, formatTime } from '../../utils/tripFormat'
import { secondaryButton } from '../operator/ui'
import { MessageIcon } from '../tourist/icons'

interface MessageCardProps {
  title: string
  /** A line under the title, e.g. the trip it is about */
  subtitle?: string
  text: string
  /** An instant, ISO 8601 */
  createdAt: string
  read: boolean
  /** "Mark as read" was clicked */
  onRead: () => void
  /** Marking it as read is on its way */
  pending: boolean
  icon?: (props: { className?: string }) => ReactNode
  /** What else can be done, next to "Mark as read" */
  children?: ReactNode
}

/**
 * A notification, like a text message: a bubble with a tail, the time and the actions under it. An unread one has an
 * orange dot and a bold title.
 */
export function MessageCard({
  title,
  subtitle,
  text,
  createdAt,
  read,
  onRead,
  pending,
  icon: Icon = MessageIcon,
  children,
}: MessageCardProps) {
  return (
    <article className="flex items-start gap-4">
      <span
        aria-hidden="true"
        className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-brand-navy text-white"
      >
        <Icon className="h-5 w-5" />
      </span>
      <div className="max-w-2xl min-w-0 flex-1">
        <div className="relative rounded-2xl rounded-tl-none bg-gray-100 px-5 py-4">
          {/* The bubble's tail, pointing at the icon */}
          <span
            aria-hidden="true"
            className="absolute top-0 -left-2.5 h-3.5 w-2.5 bg-gray-100 [clip-path:polygon(0_0,100%_0,100%_100%)]"
          />
          <h2 className={`flex items-center gap-2 text-brand-navy ${read ? 'font-medium' : 'font-bold'}`}>
            {!read && <span aria-hidden="true" className="h-2.5 w-2.5 shrink-0 rounded-full bg-brand-orange" />}
            <span className="min-w-0 break-words">
              {title}
              {!read && <span className="sr-only"> (unread)</span>}
            </span>
          </h2>
          {subtitle && <p className="mt-0.5 text-xs text-gray-500">{subtitle}</p>}
          <p className="mt-2 break-words whitespace-pre-line text-gray-800">{text}</p>
        </div>
        <div className="mt-2 flex flex-wrap items-center justify-between gap-x-4 gap-y-2 pl-1">
          <time dateTime={createdAt} className="text-xs text-gray-500">
            {formatDay(createdAt)} · {formatTime(createdAt)}
          </time>
          <div className="flex flex-wrap gap-2">
            {!read && (
              <button
                type="button"
                onClick={onRead}
                disabled={pending}
                aria-label={`Mark as read: ${title}`}
                className={`${secondaryButton} px-3 py-1.5`}
              >
                Mark as read
              </button>
            )}
            {children}
          </div>
        </div>
      </div>
    </article>
  )
}
