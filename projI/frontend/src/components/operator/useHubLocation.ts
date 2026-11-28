import { useEffect, useRef, useState } from 'react'
import { useGeocoding } from '../../hooks/useGeocoding'

interface HubLocationOptions {
  /** The address as it is in the form now */
  address: string
  /** Puts an address found from the map into the form */
  onAddress: (address: string) => void
  /** Puts a place into the form, with 6 decimals */
  onCoordinates: (latitude: string, longitude: string) => void
}

/**
 * Keeps a hub's address and its place on the map in step (SCRUM-50): a place picked on the map fills in its address,
 * unless the operator typed one; a typed address moves the marker once the operator leaves the field.
 */
export function useHubLocation({ address, onAddress, onCoordinates }: HubLocationOptions) {
  // The address last filled in from the map: a new pick replaces it, but never an address the operator typed
  const filledAddress = useRef<string | null>(null)
  const currentAddress = useRef(address)
  useEffect(() => {
    currentAddress.current = address
  }, [address])
  // The address whose place is already known, so leaving the field without changing it does not search it again
  const locatedAddress = useRef(address.trim())
  // Changes whenever a found address moves the marker, so the map centres on it
  const [mapFocus, setMapFocus] = useState(0)
  const geocoding = useGeocoding({
    onAddress: (found) => {
      const typed = currentAddress.current
      if (typed.trim() === '' || typed === filledAddress.current) applyAddress(found)
    },
    onPlace: ({ latitude, longitude }) => {
      setCoordinates(latitude, longitude)
      setMapFocus((focus) => focus + 1)
    },
  })

  function setCoordinates(latitude: number, longitude: number) {
    onCoordinates(latitude.toFixed(6), longitude.toFixed(6))
  }

  /** Takes an address found from the map, as if the operator had typed it. */
  function applyAddress(found: string) {
    filledAddress.current = found
    locatedAddress.current = found.trim()
    onAddress(found)
  }

  /** The operator picked or dragged the marker: keeps the place and looks up its address. */
  function pickLocation(latitude: number, longitude: number) {
    setCoordinates(latitude, longitude)
    geocoding.findAddress(latitude, longitude)
  }

  /** Once the operator leaves the address field, moves the marker to the address they typed. */
  function locateAddress() {
    const typed = address.trim()
    if (typed === '' || typed === locatedAddress.current) return
    locatedAddress.current = typed
    geocoding.findPlace(typed)
  }

  return { state: geocoding.state, mapFocus, pickLocation, locateAddress, applyAddress }
}
