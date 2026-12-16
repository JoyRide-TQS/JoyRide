import { render } from '@testing-library/react'
import L from 'leaflet'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { RouteStop } from '../../../types/operator'
import { RoutePreview } from './RoutePreview'

const NO_STOPS: RouteStop[] = []
const ROUTE: RouteStop[] = [
  { name: 'Start', latitude: 40.64, longitude: -8.65 },
  { name: 'End', latitude: 40.63, longitude: -8.66 },
]

function vehicleMarkers(container: HTMLElement) {
  return container.querySelectorAll('.route-vehicle-marker')
}

describe('RoutePreview', () => {
  beforeEach(() => {
    // jsdom has no ResizeObserver; the map only uses it to fit again when its box changes
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe() {}
        disconnect() {}
      },
    )
  })

  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  /** SCRUM-429: the dashboard refreshes while the trip is under way; the map must not be made again each time */
  it('moves the vehicle on the same map when it reports a new position', () => {
    const makeMap = vi.spyOn(L, 'map')
    const { container, rerender } = render(
      <RoutePreview stops={NO_STOPS} vehicle={{ latitude: 40.64, longitude: -8.65 }} label="Vehicle" />,
    )
    const marker = vehicleMarkers(container)[0]

    rerender(<RoutePreview stops={NO_STOPS} vehicle={{ latitude: 40.65, longitude: -8.64 }} label="Vehicle" />)

    expect(makeMap).toHaveBeenCalledTimes(1)
    expect(vehicleMarkers(container)).toHaveLength(1)
    expect(vehicleMarkers(container)[0]).toBe(marker)
  })

  it('keeps the map when the page renders again with the vehicle where it was', () => {
    const makeMap = vi.spyOn(L, 'map')
    const vehicle = { latitude: 40.64, longitude: -8.65 }
    const { rerender } = render(<RoutePreview stops={ROUTE} vehicle={vehicle} label="Route" />)

    rerender(<RoutePreview stops={ROUTE} vehicle={{ ...vehicle }} label="Route" />)

    expect(makeMap).toHaveBeenCalledTimes(1)
  })

  it('draws the vehicle over the route once it reports a position', () => {
    const { container, rerender } = render(<RoutePreview stops={ROUTE} label="Route" />)
    expect(vehicleMarkers(container)).toHaveLength(0)

    rerender(<RoutePreview stops={ROUTE} vehicle={{ latitude: 40.64, longitude: -8.65 }} label="Route" />)

    expect(vehicleMarkers(container)).toHaveLength(1)
    expect(container.querySelectorAll('.route-stop-marker')).toHaveLength(2)
  })

  it('shows no map without stops or a vehicle', () => {
    const { getByText } = render(<RoutePreview stops={NO_STOPS} label="Nothing" />)

    expect(getByText('No route on the map')).toBeInTheDocument()
  })
})
