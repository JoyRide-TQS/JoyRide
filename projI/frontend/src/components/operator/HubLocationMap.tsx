import { useEffect, useRef } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import markerIcon from 'leaflet/dist/images/marker-icon.png'
import markerIcon2x from 'leaflet/dist/images/marker-icon-2x.png'
import markerShadow from 'leaflet/dist/images/marker-shadow.png'

/** Where the map opens when the hub has no location yet: Aveiro, as in the form's placeholders. */
const DEFAULT_CENTER: L.LatLngTuple = [40.6411, -8.6536]
const DEFAULT_ZOOM = 13
const PLACED_ZOOM = 16

/** The form's coordinates have 6 decimal places (about 10 cm). */
const round = (value: number) => Math.round(value * 1e6) / 1e6

// Leaflet guesses the marker images' URLs from its CSS, which breaks once Vite bundles it: give them explicitly.
const markerIconOptions = L.icon({
  iconUrl: markerIcon,
  iconRetinaUrl: markerIcon2x,
  shadowUrl: markerShadow,
  iconSize: [25, 41],
  iconAnchor: [12, 41],
  shadowSize: [41, 41],
})

interface HubLocationMapProps {
  latitude: number | null
  longitude: number | null
  /** Changing it centres the map on the coordinates, e.g. once they were found from the typed address */
  focus?: number
  /** Called when the operator clicks the map or drags the marker */
  onPick: (latitude: number, longitude: number) => void
}

function validPosition(latitude: number | null, longitude: number | null): L.LatLngTuple | null {
  if (latitude === null || longitude === null) return null
  if (Math.abs(latitude) > 90 || Math.abs(longitude) > 180) return null
  return [latitude, longitude]
}

/**
 * A map (OpenStreetMap tiles) to place a hub: a click on the map or dragging the marker sets the latitude and
 * longitude, and typing them in the form moves the marker.
 */
export function HubLocationMap({ latitude, longitude, focus, onPick }: HubLocationMapProps) {
  const containerRef = useRef<HTMLDivElement>(null)
  const mapRef = useRef<L.Map | null>(null)
  const markerRef = useRef<L.Marker | null>(null)
  // The latest callback, so the map's listeners (added once) never call a stale one
  const onPickRef = useRef(onPick)
  useEffect(() => {
    onPickRef.current = onPick
  }, [onPick])

  const position = validPosition(latitude, longitude)
  const initialPosition = useRef(position)

  // Create the map once
  useEffect(() => {
    const container = containerRef.current
    if (!container) return

    const start = initialPosition.current
    const map = L.map(container, { scrollWheelZoom: false }).setView(
      start ?? DEFAULT_CENTER,
      start ? PLACED_ZOOM : DEFAULT_ZOOM,
    )
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
    }).addTo(map)

    map.on('click', (event: L.LeafletMouseEvent) => {
      onPickRef.current(round(event.latlng.lat), round(event.latlng.lng))
    })
    mapRef.current = map

    // The map is created inside a dialog that may not be laid out yet: redraw it whenever its size changes
    const observer = new ResizeObserver(() => map.invalidateSize())
    observer.observe(container)

    return () => {
      observer.disconnect()
      map.remove()
      mapRef.current = null
      markerRef.current = null
    }
  }, [])

  // Keep the marker on the form's coordinates
  const lat = position?.[0]
  const lng = position?.[1]
  useEffect(() => {
    const map = mapRef.current
    if (!map) return
    if (lat === undefined || lng === undefined) {
      markerRef.current?.remove()
      markerRef.current = null
      return
    }
    if (markerRef.current) {
      markerRef.current.setLatLng([lat, lng])
    } else {
      const marker = L.marker([lat, lng], {
        icon: markerIconOptions,
        draggable: true,
        keyboard: true,
        title: 'Hub location',
      }).addTo(map)
      marker.on('dragend', () => {
        const dropped = marker.getLatLng()
        onPickRef.current(round(dropped.lat), round(dropped.lng))
      })
      markerRef.current = marker
    }
    if (!map.getBounds().contains([lat, lng])) map.panTo([lat, lng])
  }, [lat, lng])

  // Centre on the coordinates when asked; only the focus starts it, not each change of the coordinates
  const latest = useRef(position)
  useEffect(() => {
    latest.current = position
  })
  useEffect(() => {
    const map = mapRef.current
    const target = latest.current
    if (!map || focus === undefined || focus === 0 || !target) return
    map.setView(target, Math.max(map.getZoom(), PLACED_ZOOM))
  }, [focus])

  return (
    <div>
      <div
        ref={containerRef}
        role="application"
        aria-label="Map to choose the hub's location"
        className="z-0 h-64 w-full border border-gray-300 sm:h-72"
      />
      <p className="mt-1 text-sm text-gray-500">
        Click the map or drag the marker to set the location, or type the coordinates below.
      </p>
    </div>
  )
}
