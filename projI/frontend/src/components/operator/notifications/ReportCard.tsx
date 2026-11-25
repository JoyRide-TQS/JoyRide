import { Link } from '@tanstack/react-router'
import type { CompanyProblemReport } from '../../../types/problemReport'
import { formatDay, formatTime } from '../../../utils/tripFormat'
import { MessageIcon } from '../../tourist/icons'
import { primaryButton, secondaryButton } from '../ui'

interface ReportCardProps {
  report: CompanyProblemReport
  /** The operator marked it as read, or opened its vehicle */
  onRead: () => void
  /** Marking it as read is on its way */
  pending: boolean
}

/**
 * A problem a tourist reported with a vehicle (SCRUM-65), like a text message they sent: a bubble with a tail, the time
 * and the actions under it. An unread one has an orange dot and a bold title.
 */
export function ReportCard({ report, onRead, pending }: ReportCardProps) {
  const unread = !report.read
  return (
    <article className="flex items-start gap-4">
      <span
        aria-hidden="true"
        className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-brand-navy text-white"
      >
        <MessageIcon />
      </span>
      <div className="max-w-2xl min-w-0 flex-1">
        <div className="relative rounded-2xl rounded-tl-none bg-gray-100 px-5 py-4">
          {/* The bubble's tail, pointing at the icon */}
          <span
            aria-hidden="true"
            className="absolute top-0 -left-2.5 h-3.5 w-2.5 bg-gray-100 [clip-path:polygon(0_0,100%_0,100%_100%)]"
          />
          <h2 className={`flex items-center gap-2 text-brand-navy ${unread ? 'font-bold' : 'font-medium'}`}>
            {unread && <span aria-hidden="true" className="h-2.5 w-2.5 shrink-0 rounded-full bg-brand-orange" />}
            <span className="min-w-0 break-words">
              Problem reported with {report.vehicleCode}
              {unread && <span className="sr-only"> (unread)</span>}
            </span>
          </h2>
          <p className="mt-0.5 text-xs text-gray-500">
            {report.tripTitle}
            {report.bookingCode && ` · Booking ${report.bookingCode}`}
          </p>
          <p className="mt-2 break-words whitespace-pre-line text-gray-800">{report.description}</p>
        </div>
        <div className="mt-2 flex flex-wrap items-center justify-between gap-x-4 gap-y-2 pl-1">
          <time dateTime={report.createdAt} className="text-xs text-gray-500">
            {formatDay(report.createdAt)} · {formatTime(report.createdAt)}
          </time>
          <div className="flex flex-wrap gap-2">
            {unread && (
              <button
                type="button"
                onClick={onRead}
                disabled={pending}
                aria-label={`Mark the report about ${report.vehicleCode} as read`}
                className={`${secondaryButton} px-3 py-1.5`}
              >
                Mark as read
              </button>
            )}
            <Link
              to="/operator/vehicles"
              search={{ report: report.id }}
              onClick={() => {
                if (unread) onRead()
              }}
              className={`${primaryButton} px-3 py-1.5`}
            >
              See the vehicle
            </Link>
          </div>
        </div>
      </div>
    </article>
  )
}
