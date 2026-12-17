import type { GeocodeState } from '../../hooks/useGeocoding'

const STATUS_TEXT = {
  address: {
    loading: 'Looking up the address of the place on the map…',
    'not-found': 'No address was found at the place on the map; type it.',
    error: 'Could not look up the address of the place on the map; type it.',
  },
  place: {
    loading: 'Finding the address on the map…',
    'not-found': 'This address was not found on the map; place the marker yourself.',
    error: 'Could not find the address on the map; place the marker yourself.',
  },
} as const

/**
 * How the lookups between the address and the map went: progress, a failure, or an address found on the map that the
 * operator may take instead of the one they typed.
 */
export function AddressSuggestion({
  state,
  address,
  onUse,
}: {
  state: GeocodeState
  address: string
  onUse: (address: string) => void
}) {
  if (state.status === 'loading' || state.status === 'not-found' || state.status === 'error') {
    return (
      <p role="status" className="mt-1 text-sm text-gray-500">
        {STATUS_TEXT[state.kind][state.status]}
      </p>
    )
  }
  if (state.status === 'place-found') {
    return (
      <p role="status" className="mt-1 text-sm text-gray-500">
        The marker was moved to this address; drag it if the hub is somewhere else.
      </p>
    )
  }
  if (state.status === 'address-found' && state.address !== address) {
    return (
      <p className="mt-1 text-sm text-gray-600">
        Address at the place on the map: <span className="font-medium">{state.address}</span>.{' '}
        <button
          type="button"
          onClick={() => onUse(state.address)}
          className="font-medium text-brand-navy underline underline-offset-2 hover:text-brand-orange-dark"
        >
          Use it
        </button>
      </p>
    )
  }
  return null
}
