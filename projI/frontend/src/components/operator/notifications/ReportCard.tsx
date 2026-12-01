import { Link } from '@tanstack/react-router'
import type { CompanyProblemReport } from '../../../types/problemReport'
import { MessageCard } from '../../notifications/MessageCard'
import { primaryButton } from '../../shared/ui'

interface ReportCardProps {
  report: CompanyProblemReport
  /** The operator marked it as read, or opened its vehicle */
  onRead: () => void
  /** Marking it as read is on its way */
  pending: boolean
}

/** A problem a tourist reported with a vehicle (SCRUM-65), with a link to the vehicle. */
export function ReportCard({ report, onRead, pending }: ReportCardProps) {
  return (
    <MessageCard
      title={`Problem reported with ${report.vehicleCode}`}
      subtitle={report.bookingCode ? `${report.tripTitle} · Booking ${report.bookingCode}` : report.tripTitle}
      text={report.description}
      createdAt={report.createdAt}
      read={report.read}
      onRead={onRead}
      pending={pending}
    >
      <Link
        to="/operator/vehicles"
        search={{ report: report.id }}
        onClick={() => {
          if (!report.read) onRead()
        }}
        className={`${primaryButton} px-3 py-1.5`}
      >
        See the vehicle
      </Link>
    </MessageCard>
  )
}
