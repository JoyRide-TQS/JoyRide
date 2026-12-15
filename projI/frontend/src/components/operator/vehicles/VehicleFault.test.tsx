import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Vehicle } from '../../../types/operator'
import { VehicleFault } from './VehicleFault'

const NOW = new Date('2026-12-05T10:05:00Z')

function vehicle(fault: Pick<Vehicle, 'faultCode' | 'faultSeverity' | 'faultSince'>): Vehicle {
  return {
    id: 'v-1',
    code: 'RT-TUK-01',
    type: null,
    energyType: null,
    licenceCategory: null,
    seatCapacity: 4,
    description: null,
    hubId: null,
    state: 'AVAILABLE',
    energyLevel: 80,
    repairable: true,
    lastTelemetryAt: null,
    locked: true,
    latitude: null,
    longitude: null,
    ...fault,
  }
}

describe('VehicleFault', () => {
  it('shows nothing when the vehicle has no fault', () => {
    const { container } = render(
      <VehicleFault vehicle={vehicle({ faultCode: null, faultSeverity: null, faultSince: null })} now={NOW} />,
    )

    expect(container).toBeEmptyDOMElement()
  })

  it('shows a critical fault with when it was reported', () => {
    render(
      <VehicleFault
        vehicle={vehicle({ faultCode: 'BATTERY_OVERHEAT', faultSeverity: 'CRITICAL', faultSince: '2026-12-05T10:00:00Z' })}
        now={NOW}
      />,
    )

    expect(screen.getByText('Critical fault: Battery overheat')).toBeInTheDocument()
    expect(screen.getByText('Reported 5 min ago')).toBeInTheDocument()
  })

  it('shows a fault whose severity is not known yet as a fault', () => {
    render(
      <VehicleFault vehicle={vehicle({ faultCode: 'FLAT_TIRE', faultSeverity: null, faultSince: '2026-12-05T10:00:00Z' })} now={NOW} />,
    )

    expect(screen.getByText('Fault: Flat tyre')).toBeInTheDocument()
  })

  it('gives the exact moment in Lisbon time, whatever the browser time zone', () => {
    // 1 July: Lisbon is on summer time (UTC+1)
    render(
      <VehicleFault vehicle={vehicle({ faultCode: 'FLAT_TIRE', faultSeverity: 'WARNING', faultSince: '2026-07-01T10:00:00Z' })} now={NOW} />,
    )

    expect(screen.getByText('Fault: Flat tyre')).toHaveAttribute('title', expect.stringContaining('11:00:00 (Lisbon time)'))
  })
})
