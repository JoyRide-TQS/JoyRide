import { ApiError, apiErrorMessage } from '../../../services/ApiError'

/** Grey stand-in for the trip page while it loads. */
export function LoadingTrip() {
  return (
    <div aria-label="Loading the trip" className="mt-6 motion-safe:animate-pulse">
      <div className="h-4 w-40 bg-gray-200" />
      <div className="mt-3 h-9 w-2/3 bg-gray-200" />
      <div className="mt-8 grid gap-8 md:grid-cols-12 md:gap-10">
        <div className="aspect-[2/1] bg-gray-200 md:col-span-7" />
        <div className="h-96 bg-gray-200 md:col-span-5" />
      </div>
    </div>
  )
}

/** The trip could not be loaded: it does not exist (404), or the server could not be reached. */
export function TripError({ error, onRetry }: { error: Error; onRetry: () => void }) {
  const notFound = error instanceof ApiError && error.status === 404
  return (
    <div role="alert" className="mt-6 border border-red-300 bg-red-50 px-6 py-5 text-red-800">
      <p className="font-semibold">{notFound ? 'Trip not found' : 'Could not load the trip'}</p>
      <p className="mt-1 text-sm">{notFound ? 'This trip does not exist.' : apiErrorMessage(error, error.message)}</p>
      {!notFound && (
        <button
          type="button"
          onClick={onRetry}
          className="clip-corners mt-4 bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85"
        >
          Try again
        </button>
      )}
    </div>
  )
}
