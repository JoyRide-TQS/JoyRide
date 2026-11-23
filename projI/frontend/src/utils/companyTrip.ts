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
