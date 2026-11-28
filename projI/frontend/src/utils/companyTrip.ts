import type { CompanyTrip } from '../types/operator'
import { formatDay, formatTime, isoDay } from './tripFormat'

/** What the trip still needs before tourists can see it (SCRUM-54 AC9). */
export function visibilityReason(trip: CompanyTrip): string {
  if (!trip.vehicleId && !trip.driverId) return 'needs a vehicle and a driver'
  return trip.vehicleId ? 'needs a driver' : 'needs a vehicle'
}

/** "Wed, 2 Dec · 16:00–17:30", with "(next day)" when the trip ends after midnight; in Portuguese time. */
export function scheduleText(trip: CompanyTrip): string {
  const nextDay = isoDay(trip.scheduledEnd) === isoDay(trip.scheduledStart) ? '' : ' (next day)'
  const start = trip.scheduledStart
  return `${formatDay(start)} · ${formatTime(start)}–${formatTime(trip.scheduledEnd)}${nextDay}`
}

/** How long after a trip ended its times can still be corrected (SCRUM-57 AC4, AC6). */
export const CORRECTION_PERIOD_MS = 24 * 60 * 60 * 1000

/** Whether the trip can be started now: scheduled, with a vehicle and a driver, and its scheduled start has come. */
export function canStart(trip: CompanyTrip, now: Date): boolean {
  return trip.state === 'SCHEDULED' && !!trip.vehicleId && !!trip.driverId && new Date(trip.scheduledStart) <= now
}

/** Why a scheduled trip can't be started yet (SCRUM-57 AC1). */
export function startHint(trip: CompanyTrip): string {
  if (!trip.vehicleId || !trip.driverId) return 'The trip can be started once it has a vehicle and a driver.'
  return `The trip can be started from its scheduled start, at ${formatTime(trip.scheduledStart)}.`
}

/** Whether the trip's actual times can be corrected now: in progress, or ended less than 24 hours ago. */
export function canCorrectTimes(trip: CompanyTrip, now: Date): boolean {
  if (trip.state === 'IN_PROGRESS') return true
  if (trip.state !== 'COMPLETED' || !trip.actualEnd) return false
  return now.getTime() - new Date(trip.actualEnd).getTime() < CORRECTION_PERIOD_MS
}

/** Until when a completed trip's times can still be corrected, or null if it hasn't ended. */
export function correctableUntil(trip: CompanyTrip): Date | null {
  return trip.actualEnd ? new Date(new Date(trip.actualEnd).getTime() + CORRECTION_PERIOD_MS) : null
}
