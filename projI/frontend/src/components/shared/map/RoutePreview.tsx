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
 * {@code place}, a single unnumbered marker, e.g. a hub. With {@code vehicle}, where the vehicle is now, also fitted;
 * a new position only moves its marker, so an operator who zoomed or dragged the map keeps their view.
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
  const hasVehicle = vehicleLat !== undefined && vehicleLng !== undefined
  // Where the vehicle is now, read by the map below, so that a new reading moves its marker without drawing the map again
  const vehicleRef = useRef<L.LatLngTuple | null>(null)
  const drawnRef = useRef<{ marker: L.Marker | null; fit: () => void } | null>(null)

  useEffect(() => {
    vehicleRef.current = vehicleLat !== undefined && vehicleLng !== undefined ? [vehicleLat, vehicleLng] : null
  }, [vehicleLat, vehicleLng])

  useEffect(() => {
    const container = containerRef.current
    const stopPoints: L.LatLngTuple[] = stops.map((stop) => [stop.latitude, stop.longitude])
    const points = () => (vehicleRef.current ? [...stopPoints, vehicleRef.current] : stopPoints)
    if (!container || points().length === 0) return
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
    const marker = vehicleRef.current
      ? L.marker(vehicleRef.current, {
          icon: vehicleIcon(),
          title: interactive ? 'The vehicle' : undefined,
          interactive,
          keyboard: false,
          zIndexOffset: 1000,
        }).addTo(map)
      : null

    const fit = () => {
      const all = points()
      map.invalidateSize()
      if (all.length === 1) map.setView(all[0], SINGLE_STOP_ZOOM)
      else map.fitBounds(L.latLngBounds(all), { padding: [24, 24] })
    }
    fit()
    drawnRef.current = { marker, fit }
    // The card may be laid out after the map is created: fit again when its size changes
    const observer = new ResizeObserver(fit)
    observer.observe(container)
    return () => {
      drawnRef.current = null
      observer.disconnect()
      map.remove()
    }
  }, [stops, interactive, place, hasVehicle])

  // A new reading moves the vehicle (SCRUM-432): a still map follows it, an interactive one keeps the operator's view
  useEffect(() => {
    const drawn = drawnRef.current
    if (!drawn?.marker || vehicleLat === undefined || vehicleLng === undefined) return
    drawn.marker.setLatLng([vehicleLat, vehicleLng])
    if (!interactive) drawn.fit()
  }, [vehicleLat, vehicleLng, interactive])

  if (stops.length === 0 && vehicle === undefined) {
    return (
      <div className={`flex ${height} items-center justify-center bg-gray-50 text-sm text-gray-500`}>
        No route on the map
      </div>
    )
  }
  // A group, not an image: the map has links and buttons inside (attribution, zoom)
  return <div ref={containerRef} role="group" aria-label={label} className={`z-0 ${height} w-full`} />
}
