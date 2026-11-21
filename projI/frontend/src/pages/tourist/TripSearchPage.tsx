import { useMemo, useState } from 'react'
import { TripCard } from '../../components/tourist/TripCard'
import { TripSearchBar } from '../../components/tourist/TripSearchBar'
import { MOCK_COMPANIES, MOCK_HUBS, MOCK_TRIPS } from '../../mocks/tripSearch'
import type { TripSearchFilters, TripSearchResult } from '../../types/trip'
import { isoDay } from '../../utils/tripFormat'

/**
 * Tourist home: search available trips (SCRUM-58). DESIGN STAGE: trips, hubs and companies are mock data, filtered
 * here; when connecting, GET /api/v1/trips does the filtering (and BR12) and this page only shows its answer.
 */
export function TripSearchPage() {
  const [filters, setFilters] = useState<TripSearchFilters>({})
  const today = isoDay(new Date())
  const trips = useMemo(() => filterMockTrips(MOCK_TRIPS, filters), [filters])
  const hasFilters = Object.values(filters).some((value) => value !== undefined)

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <header>
        <h1 className="mt-1 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">
          Search for trips
        </h1>
      </header>

      <div className="mt-8">
        <TripSearchBar
          filters={filters}
          onChange={setFilters}
          hubs={MOCK_HUBS}
          companies={MOCK_COMPANIES}
          today={today}
        />
      </div>

      <section aria-labelledby="results-title" className="mt-10">
        <div className="flex flex-wrap items-baseline justify-between gap-3">
          <h2 id="results-title" className="text-xl font-semibold text-brand-navy">
            {hasFilters ? 'Trips matching your filters' : 'Upcoming trips'}
          </h2>
          <p className="text-sm text-gray-500" aria-live="polite">
            {trips.length} {trips.length === 1 ? 'trip' : 'trips'} found
          </p>
        </div>

        {trips.length > 0 ? (
          <ul className="mt-5 grid gap-6 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
            {trips.map((trip) => (
              <li key={trip.id} className="flex">
                <TripCard trip={trip} />
              </li>
            ))}
          </ul>
        ) : (
          <NoTripsFound onClear={() => setFilters({})} />
        )}
      </section>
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
      <p className="mt-1 max-w-sm text-sm text-gray-600">
        Try another day, vehicle or company, or clear the filters to see every upcoming trip.
      </p>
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

/** MOCK ONLY: what the API will do. Remove when the page calls GET /api/v1/trips. */
function filterMockTrips(trips: TripSearchResult[], filters: TripSearchFilters): TripSearchResult[] {
  const companyName = MOCK_COMPANIES.find((company) => company.id === filters.companyId)?.name
  return trips.filter(
    (trip) =>
      (!filters.date || isoDay(trip.startTime) === filters.date) &&
      (!filters.companyId || trip.companyName === companyName) &&
      (!filters.vehicleType || trip.vehicleType === filters.vehicleType) &&
      (!filters.departurePoint || trip.departurePoint === filters.departurePoint),
  )
}
