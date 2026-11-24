import { useCallback, useEffect, useRef, useState } from 'react'
import { geocode, reverseGeocode, type Coordinates } from '../../services/geocoding'

/** The public Nominatim allows one request per second. */
const MIN_INTERVAL_MS = 1000

/** 'address': the address of a place picked on the map; 'place': the place of a typed address. */
export type GeocodeKind = 'address' | 'place'

export type GeocodeState =
  | { status: 'idle' }
  | { status: 'loading'; kind: GeocodeKind }
  | { status: 'address-found'; address: string }
  | { status: 'place-found' }
  | { status: 'not-found'; kind: GeocodeKind }
  | { status: 'error'; kind: GeocodeKind }

interface Callbacks {
  /** The address of the place picked on the map */
  onAddress: (address: string) => void
  /** The place of the typed address */
  onPlace: (place: Coordinates) => void
}

/**
 * Looks up the address of a place picked on the map, or the place of a typed address. Only the last lookup counts:
 * an earlier one still waiting or running is cancelled, and requests are spaced at least a second apart.
 */
export function useGeocoding(callbacks: Callbacks) {
  const [state, setState] = useState<GeocodeState>({ status: 'idle' })
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const controller = useRef<AbortController | null>(null)
  const lastRequestAt = useRef(0)
  const callbacksRef = useRef(callbacks)
  useEffect(() => {
    callbacksRef.current = callbacks
  }, [callbacks])

  const cancel = useCallback(() => {
    if (timer.current) clearTimeout(timer.current)
    timer.current = null
    controller.current?.abort()
    controller.current = null
  }, [])

  useEffect(() => cancel, [cancel])

  /** Runs a request once the last one is at least a second old, unless another lookup replaces it first. */
  const run = useCallback(
    <T>(kind: GeocodeKind, request: (signal: AbortSignal) => Promise<T | null>, found: (result: T) => void) => {
      cancel()
      setState({ status: 'loading', kind })
      const wait = Math.max(0, lastRequestAt.current + MIN_INTERVAL_MS - Date.now())
      timer.current = setTimeout(() => {
        timer.current = null
        const abort = new AbortController()
        controller.current = abort
        lastRequestAt.current = Date.now()
        request(abort.signal)
          .then((result) => {
            if (abort.signal.aborted) return
            if (result === null) setState({ status: 'not-found', kind })
            else found(result)
          })
          .catch(() => {
            if (!abort.signal.aborted) setState({ status: 'error', kind })
          })
      }, wait)
    },
    [cancel],
  )

  const findAddress = useCallback(
    (latitude: number, longitude: number) =>
      run(
        'address',
        (signal) => reverseGeocode(latitude, longitude, signal),
        (address) => {
          setState({ status: 'address-found', address })
          callbacksRef.current.onAddress(address)
        },
      ),
    [run],
  )

  const findPlace = useCallback(
    (address: string) =>
      run(
        'place',
        (signal) => geocode(address, signal),
        (place) => {
          setState({ status: 'place-found' })
          callbacksRef.current.onPlace(place)
        },
      ),
    [run],
  )

  return { state, findAddress, findPlace }
}
