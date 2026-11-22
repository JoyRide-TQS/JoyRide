import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { ItineraryLink } from '../../components/tourist/itinerary/ItineraryLink'
import { PickTripBanner } from '../../components/tourist/itinerary/PickTripBanner'
import { usePickTrip } from '../../components/tourist/itinerary/usePickTrip'
import { TripCard } from '../../components/tourist/TripCard'
import { Toast } from '../../components/tourist/Toast'
import { TripSearchBar } from '../../components/tourist/TripSearchBar'
import { ApiError, apiErrorMessage } from '../../services/ApiError'
import { getTripFilterOptions, searchTrips, tripKeys } from '../../services/trips'
import type { TripSearchFilters } from '../../types/trip'
import { isoDay } from '../../utils/tripFormat'

const route = getRouteApi('/tourist/')

/** The filter choices change only when hubs or companies are added, so they are reused for a minute. */
const FILTER_OPTIONS_STALE_MS = 60_000

/**
 * Tourist home: search available trips (SCRUM-58). The filters live in the URL (/tourist?date=…&vehicleType=…), so
 * a search survives a reload and the back button undoes a filter. GET /api/v1/trips does the filtering and BR12;
 * this page shows its answer: the trips (AC1), "No trips found" (AC2) or the API's message (AC4). Opened from the
 * itinerary (?adding=true, or ?replace=<trip> to substitute one), clicking a trip puts it in the itinerary instead.
 */
export function TripSearchPage() {
  // Picking a trip for the itinerary (SCRUM-60): adding one, or replacing one; not filters, so never sent to the API
  const { adding, replace, ...filters } = route.useSearch()
  const picking = adding === true || replace !== undefined
  const pick = usePickTrip(replace)
  const navigate = route.useNavigate()
  const today = isoDay(new Date())
  const hasFilters = Object.values(filters).some((value) => value !== undefined)

  const trips = useQuery({
    queryKey: tripKeys.search(filters),
    queryFn: ({ signal }) => searchTrips(filters, signal),
    // While a new search loads, keep showing the previous results (dimmed) instead of emptying the page
    placeholderData: keepPreviousData,
  })
  const filterOptions = useQuery({
    queryKey: tripKeys.filterOptions,
    queryFn: ({ signal }) => getTripFilterOptions(signal),
    staleTime: FILTER_OPTIONS_STALE_MS,
  })

  function setFilters(next: TripSearchFilters) {
    void navigate({ search: { ...next, adding, replace } })
  }

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <header className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="mt-1 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Search for trips</h1>
        <ItineraryLink />
      </header>
      {picking && <PickTripBanner replace={replace} />}

      <div className="mt-8">
        <TripSearchBar
          filters={filters}
          onChange={setFilters}
          departurePoints={filterOptions.data?.departurePoints ?? []}
          companies={filterOptions.data?.companies ?? []}
          vehicleTypes={filterOptions.data?.vehicleTypes ?? []}
          optionsLoading={filterOptions.isPending}
          today={today}
        />
      </div>

      <section aria-labelledby="results-title" aria-busy={trips.isFetching} className="mt-10">
        <div className="flex flex-wrap items-baseline justify-between gap-3">
          <h2 id="results-title" className="text-xl font-semibold text-brand-navy">
            {hasFilters ? 'Trips matching your filters' : 'Upcoming trips'}
          </h2>
          {trips.data && !trips.isError && (
            <p className="text-sm text-gray-500" aria-live="polite">
              {trips.data.length} {trips.data.length === 1 ? 'trip' : 'trips'} found
            </p>
          )}
        </div>

        {trips.isPending && <LoadingCards />}
        {trips.isError && (
          <SearchError error={trips.error} onRetry={() => void trips.refetch()} onClear={() => setFilters({})} />
        )}
        {trips.data && !trips.isError && trips.data.length === 0 && <NoTripsFound onClear={() => setFilters({})} />}
        {trips.data && !trips.isError && trips.data.length > 0 && (
          <ul
            className={`mt-5 grid gap-6 transition-opacity sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 ${
              trips.isPlaceholderData ? 'opacity-50' : ''
            }`}
          >
            {trips.data.map((trip) => (
              <li key={trip.id} className="flex">
                <TripCard trip={trip} onPick={picking ? () => pick.mutate(trip.id) : undefined} />
              </li>
            ))}
          </ul>
        )}
      </section>

      {pick.error && (
        <Toast key={pick.submittedAt} message={apiErrorMessage(pick.error, pick.error.message)} onClose={pick.reset} />
      )}
    </div>
  )
}

/** Grey stand-ins for the cards while the first results load. */
function LoadingCards() {
  return (
    <ul aria-label="Loading trips" className="mt-5 grid gap-6 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
      {Array.from({ length: 4 }, (_, index) => (
        <li key={index} className="border border-gray-200 bg-white motion-safe:animate-pulse">
          <div className="aspect-[4/3] bg-gray-200" />
          <div className="space-y-3 p-5">
            <div className="h-3 w-1/3 bg-gray-200" />
            <div className="h-5 w-4/5 bg-gray-200" />
            <div className="h-4 w-1/2 bg-gray-200" />
            <div className="h-4 w-2/3 bg-gray-200" />
          </div>
        </li>
      ))}
    </ul>
  )
}

/**
 * The search failed. A refused filter (400, AC4) shows the API's message and offers to clear the filters; other
 * errors (server down, network) offer to try again.
 */
function SearchError({ error, onRetry, onClear }: { error: Error; onRetry: () => void; onClear: () => void }) {
  const refusedFilter = error instanceof ApiError && error.status === 400
  const message = apiErrorMessage(error, 'Something went wrong while searching for trips.')

  return (
    <div role="alert" className="mt-5 border border-red-300 bg-red-50 px-6 py-5 text-red-800">
      <p className="font-semibold">{refusedFilter ? 'One of the filters is not valid' : 'Could not load the trips'}</p>
      <p className="mt-1 text-sm">{message}</p>
      <button
        type="button"
        onClick={refusedFilter ? onClear : onRetry}
        className="clip-corners mt-4 bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85"
      >
        {refusedFilter ? 'Clear filters' : 'Try again'}
      </button>
    </div>
  )
}

/** AC2: no trip matches the filters. An empty list with a message, never an error. */
function NoTripsFound({ onClear }: { onClear: () => void }) {
  return (
    <div className="mt-5 flex flex-col items-center border border-dashed border-gray-300 px-6 py-16 text-center">
      <span aria-hidden="true" className="flex gap-1.5">
        <span className="h-8 w-2 -skew-x-[20deg] bg-brand-yellow" />
        <span className="h-8 w-3 -skew-x-[20deg] bg-brand-orange" />
        <span className="h-8 w-2 -skew-x-[20deg] bg-brand-navy" />
      </span>
      <p className="mt-4 text-lg font-semibold text-brand-navy">No trips found</p>
      <button
        type="button"
        onClick={onClear}
        className="clip-corners mt-6 bg-brand-navy px-5 py-2.5 font-medium text-white hover:bg-brand-navy/85"
      >
        Clear filters
      </button>
    </div>
  )
}
