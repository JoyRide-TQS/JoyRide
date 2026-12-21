import { describe, expect, it } from 'vitest'
import type { Vehicle, VehicleState } from '../types/operator'
import {
  AWAITING_TELEMETRY_REFRESH_MS,
  IN_USE_REFRESH_MS,
  VEHICLES_REFRESH_MS,
  awaitsTelemetry,
  vehiclesRefreshInterval,
} from './vehicleTelemetry'

function vehicle(state: VehicleState, lastTelemetryAt: string | null): Vehicle {
  return {
    id: `vehicle-${state}-${lastTelemetryAt ?? 'none'}`,
    code: 'RT-MOL-09',
    type: 'MOLICEIRO',
    energyType: 'ELECTRIC',
    licenceCategory: 'BOAT',
    seatCapacity: 20,
    description: null,
    hubId: 'hub-1',
    state,
    energyLevel: lastTelemetryAt ? 80 : null,
    repairable: true,
    lastTelemetryAt,
    locked: lastTelemetryAt ? true : null,
    latitude: lastTelemetryAt ? 40.6412 : null,
    longitude: lastTelemetryAt ? -8.6536 : null,
    faultCode: null,
    faultSeverity: null,
    faultSince: null,
  }
}

const REPORTED = '2026-12-15T16:44:48Z'

describe('awaitsTelemetry', () => {
  it.each<VehicleState>(['INACTIVE', 'AVAILABLE', 'UNDER_MAINTENANCE'])(
    'is true for a %s vehicle that never reported',
    (state) => {
      expect(awaitsTelemetry(vehicle(state, null))).toBe(true)
    },
  )

  it('is false once the vehicle reported', () => {
    expect(awaitsTelemetry(vehicle('INACTIVE', REPORTED))).toBe(false)
  })

  it('is false for a retired vehicle, which the simulator no longer has to report', () => {
    expect(awaitsTelemetry(vehicle('RETIRED', null))).toBe(false)
  })
})

describe('vehiclesRefreshInterval', () => {
  it('asks again soon while a vehicle waits for its first reading', () => {
    const fleet = [vehicle('AVAILABLE', REPORTED), vehicle('INACTIVE', null)]
    expect(vehiclesRefreshInterval(fleet)).toBe(AWAITING_TELEMETRY_REFRESH_MS)
  })

  it('asks again often while a vehicle is out on a trip, to follow it', () => {
    const fleet = [vehicle('AVAILABLE', REPORTED), vehicle('IN_USE', REPORTED)]
    expect(vehiclesRefreshInterval(fleet)).toBe(IN_USE_REFRESH_MS)
  })

  it('asks again sooner for a vehicle waiting for its first reading than for one on a trip', () => {
    const fleet = [vehicle('IN_USE', REPORTED), vehicle('INACTIVE', null)]
    expect(vehiclesRefreshInterval(fleet)).toBe(AWAITING_TELEMETRY_REFRESH_MS)
  })

  it('goes back to the normal interval once every vehicle reported', () => {
    const fleet = [vehicle('AVAILABLE', REPORTED), vehicle('RETIRED', null)]
    expect(vehiclesRefreshInterval(fleet)).toBe(VEHICLES_REFRESH_MS)
  })

  it('uses the normal interval before the vehicles arrive', () => {
    expect(vehiclesRefreshInterval(undefined)).toBe(VEHICLES_REFRESH_MS)
  })
})
