import { useEffect, useRef } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import type { RouteStop } from '../../../types/operator'
import { osmTiles, placeIcon, routeLine, stopIcon } from './routeMarkers'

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
}

/**
 * A read-only map of a trip's route: the numbered stops and the line between them, fitted to the box. With
 * {@code place}, a single unnumbered marker, e.g. a hub.
 */
export function RoutePreview({ stops, label, interactive = false, place = false, height = 'h-44' }: RoutePreviewProps) {
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const container = containerRef.current
    if (!container || stops.length === 0) return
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

    const fit = () => {
      map.invalidateSize()
      if (stops.length === 1) map.setView([stops[0].latitude, stops[0].longitude], SINGLE_STOP_ZOOM)
      else map.fitBounds(L.latLngBounds(stops.map((stop) => [stop.latitude, stop.longitude])), { padding: [24, 24] })
    }
    fit()
    // The card may be laid out after the map is created: fit again when its size changes
    const observer = new ResizeObserver(fit)
    observer.observe(container)
    return () => {
      observer.disconnect()
      map.remove()
    }
  }, [stops, interactive, place])

  if (stops.length === 0) {
    return (
      <div className={`flex ${height} items-center justify-center bg-gray-50 text-sm text-gray-400`}>
        No route on the map
      </div>
    )
  }
  return <div ref={containerRef} role="img" aria-label={label} className={`z-0 ${height} w-full`} />
}
