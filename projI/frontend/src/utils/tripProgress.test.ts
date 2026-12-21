import { describe, expect, it } from 'vitest'
import type { DashboardBooking, TouristDashboard, TripProgress, TripState } from '../types/dashboard'
import { BOOKINGS_REFRESH_MS, TRIP_UNDER_WAY_REFRESH_MS, bookingProgress, bookingsRefreshInterval } from './tripProgress'

const NOW = new Date('2026-12-15T17:00:00Z')
const AN_HOUR_AGO = '2026-12-15T16:00:00Z'
const IN_AN_HOUR = '2026-12-15T18:00:00Z'

function booking(
  startTime: string,
  state: TripState,
  status: DashboardBooking['status'] = 'CONFIRMED',
  progress: Partial<TripProgress> = {},
): DashboardBooking {
  return {
    id: `booking-${startTime}-${state}`,
    seats: 1,
    price: 12,
    status,
    code: 'BK-TEST01',
    itineraryId: null,
    trip: {
      id: 'trip-1',
      title: 'Synthetic canal tour',
      companyName: 'Synthetic Tours',
      vehicleType: 'MOLICEIRO',
      departurePoint: 'Hub Ria',
      startTime,
      endTime: IN_AN_HOUR,
      price: 12,
    },
    payment: { id: 'payment-1', amount: 12, method: 'CARD', status: 'SUCCEEDED' },
    cancellable: false,
    refundPercentNow: null,
    progress: { state, actualStart: null, actualEnd: null, vehicle: null, ...progress },
  }
}

function dashboard(active: DashboardBooking[]): TouristDashboard {
  return {
    bookings: { active, past: [], itineraries: [] },
    charges: { entries: [], totalPaid: 0, totalRefunded: 0, totalSpent: 0 },
  }
}

describe('bookingProgress', () => {
  it('is upcoming before the scheduled start', () => {
    expect(bookingProgress(booking(IN_AN_HOUR, 'SCHEDULED'), NOW)).toBe('upcoming')
  })

  it('is starting late when the scheduled start passed but the operator has not started the trip', () => {
    expect(bookingProgress(booking(AN_HOUR_AGO, 'SCHEDULED'), NOW)).toBe('startingLate')
  })

  it('is under way once the operator started the trip, even before its scheduled start', () => {
    expect(bookingProgress(booking(IN_AN_HOUR, 'IN_PROGRESS', 'CONFIRMED', { actualStart: NOW.toISOString() }), NOW)).toBe(
      'underWay',
    )
  })

  it('is completed once the trip ended, or the booking is', () => {
    expect(bookingProgress(booking(AN_HOUR_AGO, 'COMPLETED'), NOW)).toBe('completed')
    expect(bookingProgress(booking(AN_HOUR_AGO, 'IN_PROGRESS', 'COMPLETED'), NOW)).toBe('completed')
  })
})

describe('bookingsRefreshInterval', () => {
  it('asks again often while one of the trips is in progress, so the vehicle follows it', () => {
    const active = [booking(IN_AN_HOUR, 'SCHEDULED'), booking(AN_HOUR_AGO, 'IN_PROGRESS')]
    expect(bookingsRefreshInterval(dashboard(active))).toBe(TRIP_UNDER_WAY_REFRESH_MS)
  })

  it('uses the normal interval when no trip is in progress', () => {
    expect(bookingsRefreshInterval(dashboard([booking(AN_HOUR_AGO, 'SCHEDULED')]))).toBe(BOOKINGS_REFRESH_MS)
  })

  it('uses the normal interval before the bookings arrive', () => {
    expect(bookingsRefreshInterval(undefined)).toBe(BOOKINGS_REFRESH_MS)
  })
})
