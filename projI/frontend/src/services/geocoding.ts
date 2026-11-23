/**
 * Geocoding with Nominatim, OpenStreetMap's geocoder: a hub's address from where the operator placed it on the map,
 * and the place of the address the operator typed. The URL comes from VITE_GEOCODING_URL (see .env.example); it
 * defaults to the public Nominatim, whose usage policy allows at most one request per second.
 */
const GEOCODING_URL = (import.meta.env.VITE_GEOCODING_URL || 'https://nominatim.openstreetmap.org').replace(/\/+$/, '')

/** The parts of a Nominatim address we use; every one of them is optional. */
interface NominatimAddress {
  road?: string
  pedestrian?: string
  footway?: string
  square?: string
  house_number?: string
  city?: string
  town?: string
  village?: string
  municipality?: string
  postcode?: string
}

interface NominatimResponse {
  display_name?: string
  name?: string
  address?: NominatimAddress
  error?: string
}

/** The longest address the backend accepts (HubRequest). */
const MAX_ADDRESS_LENGTH = 255

/**
 * "Rua de Coimbra 12, 3810-084 Aveiro": the street (and number), the postcode and the place, or Nominatim's full name
 * when there is no street.
 */
export function formatAddress(result: NominatimResponse): string | null {
  const address = result.address ?? {}
  const street = address.road ?? address.pedestrian ?? address.square ?? address.footway ?? result.name
  const town = address.city ?? address.town ?? address.village ?? address.municipality
  const place = [address.postcode, town].filter(Boolean).join(' ')
  let text: string | undefined
  if (street) {
    const withNumber = address.house_number ? `${street} ${address.house_number}` : street
    text = place ? `${withNumber}, ${place}` : withNumber
  } else {
    text = result.display_name
  }
  const trimmed = text?.trim()
  return trimmed ? trimmed.slice(0, MAX_ADDRESS_LENGTH) : null
}

/** The address at these coordinates, or null when there is none (e.g. in the sea). */
export async function reverseGeocode(
  latitude: number,
  longitude: number,
  signal?: AbortSignal,
): Promise<string | null> {
  const params = new URLSearchParams({
    format: 'jsonv2',
    lat: String(latitude),
    lon: String(longitude),
    zoom: '18',
    addressdetails: '1',
  })
  const response = await fetch(`${GEOCODING_URL}/reverse?${params}`, {
    signal,
    headers: { Accept: 'application/json' },
  })
  if (!response.ok) throw new Error(`Reverse geocoding failed: HTTP ${response.status}`)
  const result = (await response.json()) as NominatimResponse
  if (result.error) return null
  return formatAddress(result)
}

/** A place found for an address. */
export interface Coordinates {
  latitude: number
  longitude: number
}

/**
 * The place of an address typed by the operator (the best match in Portugal, where JoyRide's hubs are), or null when
 * none matches. Nominatim forbids searching as the user types: call it once the address is complete.
 */
export async function geocode(address: string, signal?: AbortSignal): Promise<Coordinates | null> {
  const params = new URLSearchParams({ format: 'jsonv2', q: address, limit: '1', countrycodes: 'pt' })
  const response = await fetch(`${GEOCODING_URL}/search?${params}`, {
    signal,
    headers: { Accept: 'application/json' },
  })
  if (!response.ok) throw new Error(`Geocoding failed: HTTP ${response.status}`)
  const results = (await response.json()) as { lat?: string; lon?: string }[]
  const latitude = Number(results[0]?.lat)
  const longitude = Number(results[0]?.lon)
  if (!results[0] || !Number.isFinite(latitude) || !Number.isFinite(longitude)) return null
  return { latitude, longitude }
}
