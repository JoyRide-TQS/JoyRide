import { useEffect, useRef } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import type { RouteStop } from '../../../types/operator'
import { osmTiles, placeIcon, routeLine, stopIcon, vehicleIcon } from './routeMarkers'

const PREVIEW_MARKER_SIZE = 22
const SINGLE_STOP_ZOOM = 15

interface RoutePreviewProps {
  stops: RouteStop[]
  label: string
  /** Lets the operator drag and zoom the map (on a details page); a card's map is still, so the page scrolls over it */
  interactive?: boolean
  /** One place (e.g. a hub) instead of numbered stops */
  place?: boolean
  /** Tailwind height of the map */
  height?: string
  /** Where the trip's vehicle is now (SCRUM-429), drawn over the route */
  vehicle?: { latitude: number; longitude: number }
}

/**
 * A read-only map of a trip's route: the numbered stops and the line between them, fitted to the box. With
 * {@code place}, a single unnumbered marker, e.g. a hub. With {@code vehicle}, where the vehicle is now, also fitted.
 */
export function RoutePreview({
  stops,
  label,
  interactive = false,
  place = false,
  height = 'h-44',
  vehicle,
}: RoutePreviewProps) {
  const containerRef = useRef<HTMLDivElement>(null)
  const vehicleLat = vehicle?.latitude
  const vehicleLng = vehicle?.longitude

  useEffect(() => {
    const container = containerRef.current
    const points: L.LatLngTuple[] = stops.map((stop) => [stop.latitude, stop.longitude])
    if (vehicleLat !== undefined && vehicleLng !== undefined) points.push([vehicleLat, vehicleLng])
    if (!container || points.length === 0) return
    const map = L.map(container, {
      zoomControl: interactive,
      dragging: interactive,
      scrollWheelZoom: false,
      doubleClickZoom: interactive,
      boxZoom: interactive,
      keyboard: interactive,
      touchZoom: interactive,
    })
    osmTiles().addTo(map)
    if (stops.length > 1) routeLine(stops).addTo(map)
    stops.forEach((stop, index) => {
      L.marker([stop.latitude, stop.longitude], {
        icon: place ? placeIcon() : stopIcon(index, stops.length, PREVIEW_MARKER_SIZE),
        title: interactive ? stop.name : undefined,
        interactive,
        keyboard: false,
      }).addTo(map)
    })
    if (vehicleLat !== undefined && vehicleLng !== undefined) {
      L.marker([vehicleLat, vehicleLng], {
        icon: vehicleIcon(),
        title: interactive ? 'The vehicle' : undefined,
        interactive,
        keyboard: false,
        zIndexOffset: 1000,
      }).addTo(map)
    }

    const fit = () => {
      map.invalidateSize()
      if (points.length === 1) map.setView(points[0], SINGLE_STOP_ZOOM)
      else map.fitBounds(L.latLngBounds(points), { padding: [24, 24] })
    }
    fit()
    // The card may be laid out after the map is created: fit again when its size changes
    const observer = new ResizeObserver(fit)
    observer.observe(container)
    return () => {
      observer.disconnect()
      map.remove()
    }
  }, [stops, interactive, place, vehicleLat, vehicleLng])

  if (stops.length === 0 && vehicle === undefined) {
    return (
      <div className={`flex ${height} items-center justify-center bg-gray-50 text-sm text-gray-400`}>
        No route on the map
      </div>
    )
  }
  return <div ref={containerRef} role="img" aria-label={label} className={`z-0 ${height} w-full`} />
}
