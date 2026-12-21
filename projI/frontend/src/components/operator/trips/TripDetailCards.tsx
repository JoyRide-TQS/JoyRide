import type { CompanyTrip } from '../../../types/operator'
import { canCorrectTimes, canStart, correctableUntil, startHint, visibilityReason } from '../../../utils/companyTrip'
import { formatDuration, formatLongDay, formatPrice, formatTime, isoDay, seatsLabel } from '../../../utils/tripFormat'
import { DetailCard, DetailRow } from '../DetailParts'
import { secondaryButton } from '../../shared/ui'

/** When the trip runs, in Portuguese time: as scheduled and, once it started, as it really ran (SCRUM-57). */
export function TripWhenCard({ trip, now }: { trip: CompanyTrip; now: Date }) {
  const nextDay = isoDay(trip.scheduledEnd) !== isoDay(trip.scheduledStart)
  const waitingToStart = trip.state === 'SCHEDULED' && !canStart(trip, now)
  const correctionDeadline = trip.state === 'COMPLETED' ? correctableUntil(trip) : null

  return (
    <DetailCard id="trip-when" title="When">
      <dl className="mt-2 divide-y divide-gray-100">
        <DetailRow label="Day">{formatLongDay(trip.scheduledStart)}</DetailRow>
        <DetailRow label="Time">
          {formatTime(trip.scheduledStart)}–{formatTime(trip.scheduledEnd)}
          {nextDay && ' (next day)'}
        </DetailRow>
        <DetailRow label="Duration">{formatDuration(trip.durationMinutes)}</DetailRow>
        {trip.actualStart && (
          <DetailRow label="Actual start">
            {formatTime(trip.actualStart)}
            {isoDay(trip.actualStart) !== isoDay(trip.scheduledStart) && `, ${formatLongDay(trip.actualStart)}`}
          </DetailRow>
        )}
        {trip.actualEnd && (
          <DetailRow label="Actual end">
            {formatTime(trip.actualEnd)}
            {isoDay(trip.actualEnd) !== isoDay(trip.actualStart ?? trip.scheduledStart) &&
              `, ${formatLongDay(trip.actualEnd)}`}
          </DetailRow>
        )}
      </dl>
      <p className="mt-2 text-xs text-gray-500">Times are in Portuguese time.</p>
      {waitingToStart && <p className="mt-2 text-sm text-gray-600">{startHint(trip)}</p>}
      {correctionDeadline && (
        <p className="mt-2 text-sm text-gray-600">
          {canCorrectTimes(trip, now)
            ? `Its times can be corrected until ${formatTime(correctionDeadline)}, ${formatLongDay(correctionDeadline)}.`
            : 'The 24 hours to correct its times have passed.'}
        </p>
      )}
    </DetailCard>
  )
}

/** How many seats the trip has and what they cost. */
export function TripSeatsCard({ trip }: { trip: CompanyTrip }) {
  return (
    <DetailCard id="trip-seats" title="Seats and price">
      <dl className="mt-2 divide-y divide-gray-100">
        <DetailRow label="Capacity">{seatsLabel(trip.capacity)}</DetailRow>
        <DetailRow label="Price per seat">{formatPrice(trip.pricePerSeat)}</DetailRow>
        <DetailRow label="Full trip">{formatPrice(trip.pricePerSeat * trip.capacity)}</DetailRow>
      </dl>
    </DetailCard>
  )
}

/**
 * The trip's vehicle and driver, which decide whether tourists see it (SCRUM-54 AC9); a scheduled trip can be given
 * them, or have them replaced (SCRUM-56).
 */
export function TripCrewCard({ trip, onAssign }: { trip: CompanyTrip; onAssign: () => void }) {
  // Only a scheduled trip can be assigned (SCRUM-56 AC10)
  const action = trip.state === 'SCHEDULED' && (
    <button type="button" className={secondaryButton} onClick={onAssign}>
      {trip.vehicleId || trip.driverId ? 'Change' : 'Assign'}
    </button>
  )

  return (
    <DetailCard id="trip-crew" title="Vehicle and driver" action={action}>
      <dl className="mt-2 divide-y divide-gray-100">
        <DetailRow label="Vehicle">
          {trip.vehicleId ? (trip.vehicleCode ?? 'Assigned') : <span className="text-gray-500">Not assigned</span>}
        </DetailRow>
        <DetailRow label="Driver">
          {trip.driverId ? (trip.driverName ?? 'Assigned') : <span className="text-gray-500">Not assigned</span>}
        </DetailRow>
      </dl>
      <p
        className={`mt-3 px-4 py-3 text-sm ${
          trip.visibleToTourists ? 'bg-emerald-50 text-emerald-800' : 'bg-brand-yellow/15 text-brand-navy'
        }`}
      >
        {trip.visibleToTourists
          ? 'Tourists can find and book this trip.'
          : `Tourists don't see this trip yet: it ${visibilityReason(trip)}.`}
      </p>
    </DetailCard>
  )
}
