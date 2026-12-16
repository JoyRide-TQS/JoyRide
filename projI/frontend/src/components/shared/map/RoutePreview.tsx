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
  const mapRef = useRef<L.Map | null>(null)
  const vehicleMarkerRef = useRef<L.Marker | null>(null)
  const fitRef = useRef<(() => void) | null>(null)
  const vehicleLat = vehicle?.latitude
  const vehicleLng = vehicle?.longitude
  const hasVehicle = vehicleLat !== undefined && vehicleLng !== undefined

  // The map, its route and its stops: made again only when they change, not when the vehicle moves
  useEffect(() => {
    const container = containerRef.current
    if (!container || (stops.length === 0 && !hasVehicle)) return
    const map = L.map(container, {
      zoomControl: interactive,
      dragging: interactive,
      scrollWheelZoom: false,
      doubleClickZoom: interactive,
      boxZoom: interactive,
      keyboard: interactive,
      touchZoom: interactive,
    })
    mapRef.current = map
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

    const fit = () => {
      const points: L.LatLngExpression[] = stops.map((stop) => [stop.latitude, stop.longitude])
      const vehicleMarker = vehicleMarkerRef.current
      if (vehicleMarker) points.push(vehicleMarker.getLatLng())
      if (points.length === 0) return
      map.invalidateSize()
      if (points.length === 1) map.setView(points[0], SINGLE_STOP_ZOOM)
      else map.fitBounds(L.latLngBounds(points), { padding: [24, 24] })
    }
    fitRef.current = fit
    fit()
    // The card may be laid out after the map is created: fit again when its size changes
    const observer = new ResizeObserver(fit)
    observer.observe(container)
    return () => {
      observer.disconnect()
      map.remove()
      mapRef.current = null
      vehicleMarkerRef.current = null
      fitRef.current = null
    }
  }, [stops, interactive, place, hasVehicle])

  // Where the vehicle is: its marker moves on the same map, which only follows it if it leaves the view
  useEffect(() => {
    const map = mapRef.current
    if (!map || vehicleLat === undefined || vehicleLng === undefined) return
    const position: L.LatLngTuple = [vehicleLat, vehicleLng]
    const marker = vehicleMarkerRef.current
    if (!marker) {
      vehicleMarkerRef.current = L.marker(position, {
        icon: vehicleIcon(),
        title: interactive ? 'The vehicle' : undefined,
        interactive,
        keyboard: false,
        zIndexOffset: 1000,
      }).addTo(map)
      fitRef.current?.()
      return
    }
    marker.setLatLng(position)
    if (stops.length === 0) map.panTo(position)
    else if (!map.getBounds().contains(position)) fitRef.current?.()
  }, [stops, interactive, place, hasVehicle, vehicleLat, vehicleLng])

  if (stops.length === 0 && vehicle === undefined) {
    return (
      <div className={`flex ${height} items-center justify-center bg-gray-50 text-sm text-gray-400`}>
        No route on the map
      </div>
    )
  }
  return <div ref={containerRef} role="img" aria-label={label} className={`z-0 ${height} w-full`} />
}
