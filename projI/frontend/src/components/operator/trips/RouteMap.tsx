import { useEffect, useRef } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import type { RouteStop } from '../../../types/operator'
import { osmTiles, routeLine, stopIcon } from '../../shared/map/routeMarkers'

/** Where the map opens before a hub is chosen: Aveiro. */
const DEFAULT_CENTER: L.LatLngTuple = [40.6411, -8.6536]
const DEFAULT_ZOOM = 13
const HUB_ZOOM = 15
/** The form's coordinates have 6 decimal places (about 10 cm). */
const round = (value: number) => Math.round(value * 1e6) / 1e6

interface RouteMapProps {
  stops: RouteStop[]
  /** The departure hub, where the map centres when it changes */
  hub?: { latitude: number; longitude: number }
  /** A click on the map adds a stop there, at the end of the route */
  onAdd: (latitude: number, longitude: number) => void
  /** A stop was dragged */
  onMove: (index: number, latitude: number, longitude: number) => void
}

/**
 * The route of a trip on an OpenStreetMap map (SCRUM-54): numbered stops joined by a line, in order. A click adds a
 * stop at the end and the stops can be dragged; their names and order are edited in the list below the map.
 */
export function RouteMap({ stops, hub, onAdd, onMove }: RouteMapProps) {
  const containerRef = useRef<HTMLDivElement>(null)
  const mapRef = useRef<L.Map | null>(null)
  const layerRef = useRef<L.LayerGroup | null>(null)
  // The latest callbacks, so the map's listeners (added once) never call stale ones
  const callbacks = useRef({ onAdd, onMove })
  useEffect(() => {
    callbacks.current = { onAdd, onMove }
  }, [onAdd, onMove])

  // Create the map once
  useEffect(() => {
    const container = containerRef.current
    if (!container) return
    const map = L.map(container, { scrollWheelZoom: false }).setView(DEFAULT_CENTER, DEFAULT_ZOOM)
    osmTiles().addTo(map)
    map.on('click', (event: L.LeafletMouseEvent) => {
      callbacks.current.onAdd(round(event.latlng.lat), round(event.latlng.lng))
    })
    layerRef.current = L.layerGroup().addTo(map)
    mapRef.current = map

    // The map is created inside a dialog that may not be laid out yet: redraw it whenever its size changes
    const observer = new ResizeObserver(() => map.invalidateSize())
    observer.observe(container)
    return () => {
      observer.disconnect()
      map.remove()
      mapRef.current = null
      layerRef.current = null
    }
  }, [])

  // Centre on the hub when one is chosen
  const hubLat = hub?.latitude
  const hubLng = hub?.longitude
  useEffect(() => {
    if (hubLat === undefined || hubLng === undefined) return
    mapRef.current?.setView([hubLat, hubLng], HUB_ZOOM)
  }, [hubLat, hubLng])

  // Draw the stops and the line between them
  useEffect(() => {
    const layer = layerRef.current
    if (!layer) return
    layer.clearLayers()
    const points = stops.map((stop) => L.latLng(stop.latitude, stop.longitude))
    if (points.length > 1) {
      routeLine(stops).addTo(layer)
    }
    stops.forEach((stop, index) => {
      const marker = L.marker(points[index], {
        icon: stopIcon(index, stops.length),
        draggable: true,
        keyboard: true,
        title: `${index + 1}. ${stop.name || 'Unnamed stop'}`,
      })
      marker.on('dragend', () => {
        const dropped = marker.getLatLng()
        callbacks.current.onMove(index, round(dropped.lat), round(dropped.lng))
      })
      marker.addTo(layer)
    })
  }, [stops])

  return (
    <div
      ref={containerRef}
      role="application"
      aria-label="Map of the trip's route: click to add a stop"
      className="z-0 h-72 w-full border border-gray-300 sm:h-80"
    />
  )
}
