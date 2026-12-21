import { useNow } from '../../../hooks/useNow'
import type { DashboardBooking } from '../../../types/dashboard'
import { isReportable } from '../../../utils/dashboard'
import { formatDay, formatPrice, formatTime, seatsLabel } from '../../../utils/tripFormat'
import { CalendarIcon, SeatIcon } from '../../shared/icons'
import { TripImage } from '../TripImage'
import { CancelButton, PaymentLine, ReportProblemButton, StatusBadge } from './BookingParts'
import { TripProgressNote } from './TripProgressNote'

interface SingleTripCardProps {
  booking: DashboardBooking
  onCancel: () => void
  cancelling: boolean
  onReport: () => void
}

/**
 * A paid booking of a single trip, with the trip's image, how it is really going (with its vehicle on a map while it
 * is under way), how it was paid and, while it can be, "Cancel"; once it is completed, "Report a problem" (SCRUM-65).
 */
export function SingleTripCard({ booking, onCancel, cancelling, onReport }: SingleTripCardProps) {
  const { trip } = booking
  const now = new Date(useNow(30_000))
  return (
    <article className="flex flex-col border border-gray-200 bg-white sm:flex-row">
      <div className="sm:w-56 sm:shrink-0 lg:w-64">
        <TripImage vehicleType={trip.vehicleType} />
      </div>
      <div className="min-w-0 flex-1 p-5">
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
          <div className="min-w-0">
            <StatusBadge booking={booking} now={now} />
            <h3 className="mt-1 font-semibold text-brand-navy">{trip.title}</h3>
          </div>
          <p className="text-lg font-bold text-brand-navy">{formatPrice(booking.price)}</p>
        </div>
        <p className="text-sm text-gray-600">
          {trip.companyName}
          {trip.departurePoint && ` · ${trip.departurePoint}`}
        </p>
        <p className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-gray-700">
          <span className="flex items-center gap-1.5">
            <CalendarIcon className="h-4 w-4" />
            {formatDay(trip.startTime)} · {formatTime(trip.startTime)}–{formatTime(trip.endTime)}
          </span>
          <span className="flex items-center gap-1.5">
            <SeatIcon />
            {seatsLabel(booking.seats)}
          </span>
        </p>
        <TripProgressNote booking={booking} now={now} />
        <div className="mt-3 flex flex-wrap items-end justify-between gap-3 border-t border-gray-100 pt-3">
          <PaymentLine booking={booking} />
          {booking.cancellable && (
            <CancelButton label={`Cancel ${trip.title}`} onClick={onCancel} disabled={cancelling} />
          )}
          {isReportable(booking) && <ReportProblemButton tripTitle={trip.title} onClick={onReport} />}
        </div>
      </div>
    </article>
  )
}
