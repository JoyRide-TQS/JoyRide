import L from 'leaflet'
import type { RouteStop } from '../../../types/operator'

const MARKER_SIZE = 28

/** A numbered disc; the departure and arrival points are orange (index.css). Only the number goes into its HTML. */
export function stopIcon(index: number, count: number, size = MARKER_SIZE): L.DivIcon {
  const ends = index === 0 || index === count - 1
  return L.divIcon({
    className: ends ? 'route-stop-marker route-stop-marker--ends' : 'route-stop-marker',
    html: String(index + 1),
    iconSize: [size, size],
    iconAnchor: [size / 2, size / 2],
  })
}

/** A single place, e.g. a hub: an orange disc without a number. */
export function placeIcon(size = MARKER_SIZE): L.DivIcon {
  return L.divIcon({
    className: 'route-stop-marker route-stop-marker--ends',
    html: '',
    iconSize: [size, size],
    iconAnchor: [size / 2, size / 2],
  })
}

/** Where a vehicle is now, from its telemetry (SCRUM-429): a yellow disc with a white ring. */
export function vehicleIcon(size = MARKER_SIZE): L.DivIcon {
  return L.divIcon({
    className: 'route-vehicle-marker',
    html: '',
    iconSize: [size, size],
    iconAnchor: [size / 2, size / 2],
  })
}

/** The dashed line joining the stops, in order. */
export function routeLine(stops: RouteStop[]): L.Polyline {
  return L.polyline(
    stops.map((stop) => L.latLng(stop.latitude, stop.longitude)),
    { color: '#16243f', weight: 3, opacity: 0.7, dashArray: '6 6' },
  )
}

/** OpenStreetMap's tiles, with the attribution its usage policy requires. */
export function osmTiles(): L.TileLayer {
  return L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
  })
}
