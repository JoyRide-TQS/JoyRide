import type { DashboardBooking, TouristDashboard } from '../types/dashboard'

/** How a paid booking's trip is going, as the tourist's dashboard shows it. */
export type BookingProgress = 'upcoming' | 'startingLate' | 'underWay' | 'completed'

/** How often "My bookings" asks again: a trip ends, or a refund goes through, while the page is open. */
export const BOOKINGS_REFRESH_MS = 60_000
/** How often while one of the tourist's trips is in progress, so its vehicle's position follows it (SCRUM-429). */
export const TRIP_UNDER_WAY_REFRESH_MS = 10_000

/**
 * Completed once the booking is; under way once the operator really started the trip; starting late when its
 * scheduled start passed but the operator has not started it yet; else upcoming.
 */
export function bookingProgress(booking: DashboardBooking, now: Date): BookingProgress {
  const { state } = booking.progress
  if (booking.status === 'COMPLETED' || state === 'COMPLETED') return 'completed'
  if (state === 'IN_PROGRESS') return 'underWay'
  if (new Date(booking.trip.startTime).getTime() <= now.getTime()) return 'startingLate'
  return 'upcoming'
}

/** The refresh interval of "My bookings" for what it last got; none yet means the normal one. */
export function bookingsRefreshInterval(dashboard: TouristDashboard | undefined): number {
  const underWay = dashboard?.bookings.active.some((booking) => booking.progress.state === 'IN_PROGRESS')
  return underWay ? TRIP_UNDER_WAY_REFRESH_MS : BOOKINGS_REFRESH_MS
}
