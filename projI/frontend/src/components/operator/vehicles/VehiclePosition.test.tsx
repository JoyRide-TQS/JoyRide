import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Vehicle } from '../../../types/operator'
import { VehiclePosition } from './VehiclePosition'

const NOW = new Date('2026-12-05T10:05:00Z')

function vehicle(telemetry: Pick<Vehicle, 'latitude' | 'longitude' | 'locked' | 'lastTelemetryAt'>): Vehicle {
  return {
    id: 'v-1',
    code: 'RT-TUK-01',
    type: null,
    energyType: null,
    licenceCategory: null,
    seatCapacity: 4,
    description: null,
    hubId: null,
    state: 'IN_USE',
    energyLevel: 64.5,
    repairable: true,
    faultCode: null,
    faultSeverity: null,
    faultSince: null,
    ...telemetry,
  }
}

describe('VehiclePosition', () => {
  it('says there is no position when the vehicle never reported one', () => {
    render(
      <VehiclePosition
        vehicle={vehicle({ latitude: null, longitude: null, locked: null, lastTelemetryAt: null })}
        now={NOW}
      />,
    )

    expect(screen.getByText('No position')).toBeInTheDocument()
  })

  it('shows the coordinates, the lock state and how old the reading is', () => {
    render(
      <VehiclePosition
        vehicle={vehicle({
          latitude: 40.6411,
          longitude: -8.6536,
          locked: false,
          lastTelemetryAt: '2026-12-05T10:03:00Z',
        })}
        now={NOW}
      />,
    )

    expect(screen.getByText('40.64110, -8.65360')).toBeInTheDocument()
    expect(screen.getByText('Unlocked')).toBeInTheDocument()
    expect(screen.getByText('Updated 2 min ago')).toBeInTheDocument()
  })
})
