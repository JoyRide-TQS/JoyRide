import { describe, expect, it } from 'vitest'
import type { CompanyTrip, TripState, Vehicle } from '../types/operator'
import { followsVehicle, tripVehiclePosition } from './tripVehicle'

const VEHICLE_ID = 'vehicle-1'

function trip(state: TripState, vehicleId: string | null = VEHICLE_ID): CompanyTrip {
  return {
    id: 'trip-1',
    title: 'Synthetic canal tour',
    hubId: 'hub-1',
    hubName: 'Hub Ria',
    route: [{ name: 'Hub Ria', latitude: 40.6411, longitude: -8.6536 }],
    scheduledStart: '2026-12-15T17:00:00Z',
    scheduledEnd: '2026-12-15T17:30:00Z',
    durationMinutes: 30,
    capacity: 10,
    pricePerSeat: 5,
    state,
    actualStart: state === 'SCHEDULED' ? null : '2026-12-15T17:00:00Z',
    actualEnd: state === 'COMPLETED' ? '2026-12-15T17:30:00Z' : null,
    vehicleId,
    vehicleCode: vehicleId ? 'RT-MOL-09' : null,
    driverId: 'driver-1',
    driverName: 'Synthetic Driver',
    visibleToTourists: true,
  }
}

function vehicle(id: string, latitude: number | null, longitude: number | null): Vehicle {
  return {
    id,
    code: 'RT-MOL-09',
    type: 'MOLICEIRO',
    energyType: 'ELECTRIC',
    licenceCategory: 'BOAT',
    seatCapacity: 20,
    description: null,
    hubId: 'hub-1',
    state: 'IN_USE',
    energyLevel: 90,
    repairable: true,
    lastTelemetryAt: latitude === null ? null : '2026-12-15T17:05:00Z',
    locked: false,
    latitude,
    longitude,
    faultCode: null,
    faultSeverity: null,
    faultSince: null,
  }
}

describe('followsVehicle', () => {
  it('follows the vehicle of a trip in progress', () => {
    expect(followsVehicle(trip('IN_PROGRESS'))).toBe(true)
  })

  it.each<TripState>(['SCHEDULED', 'COMPLETED', 'CANCELLED'])('does not follow it while the trip is %s', (state) => {
    expect(followsVehicle(trip(state))).toBe(false)
  })

  it('has nothing to follow without a vehicle', () => {
    expect(followsVehicle(trip('IN_PROGRESS', null))).toBe(false)
  })
})

describe('tripVehiclePosition', () => {
  const fleet = [vehicle('other', 40.65, -8.66), vehicle(VEHICLE_ID, 40.64154, -8.65224)]

  it('is where the trip vehicle last reported while the trip runs', () => {
    expect(tripVehiclePosition(trip('IN_PROGRESS'), fleet)).toEqual({ latitude: 40.64154, longitude: -8.65224 })
  })

  it('is none once the trip ended', () => {
    expect(tripVehiclePosition(trip('COMPLETED'), fleet)).toBeUndefined()
  })

  it('is none before the fleet arrives', () => {
    expect(tripVehiclePosition(trip('IN_PROGRESS'), undefined)).toBeUndefined()
  })

  it('is none if the vehicle has not reported a position yet', () => {
    expect(tripVehiclePosition(trip('IN_PROGRESS'), [vehicle(VEHICLE_ID, null, null)])).toBeUndefined()
  })

  it('is none if the vehicle is not in the fleet', () => {
    expect(tripVehiclePosition(trip('IN_PROGRESS'), [vehicle('other', 40.65, -8.66)])).toBeUndefined()
  })
})
