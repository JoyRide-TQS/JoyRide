import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Dialog } from '../../components/operator/Dialog'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { TripForm } from '../../components/operator/trips/TripForm'
import { TripCard } from '../../components/operator/trips/TripCard'
import { primaryButton } from '../../components/operator/ui'
import { companyTripKeys, listCompanyTrips } from '../../services/companyTrips'
import { hubKeys, listHubs } from '../../services/hubs'

/**
 * The pre-planned trips of the operator's company (SCRUM-54), soonest first, as cards with a map of their course, the
 * stops, the schedule in Portuguese time, duration, seats and price. The operator creates trips in a form on top of the page. A new trip is scheduled
 * but hidden from tourists until it has a vehicle and a driver; the list says so.
 */
export function TripsPage() {
  const [creating, setCreating] = useState(false)
  const [savedMessage, setSavedMessage] = useState<string | null>(null)

  const trips = useQuery({ queryKey: companyTripKeys.all, queryFn: ({ signal }) => listCompanyTrips(signal) })
  // For the form's choice of departure hub
  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })

  function startCreating() {
    setSavedMessage(null)
    setCreating(true)
  }

  const createButton = (
    <button type="button" className={primaryButton} onClick={startCreating} disabled={hubs.isPending}>
      Create trip
    </button>
  )

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Trips">
        {trips.data && trips.data.length > 0 && createButton}
      </PageHeader>
      <p className="mt-3 max-w-2xl text-gray-600">
        The tours your company offers. Tourists see a trip once it has a vehicle and a driver.
      </p>

      {savedMessage && (
        <Notice tone="success" onDismiss={() => setSavedMessage(null)}>
          {savedMessage}
        </Notice>
      )}

      <section aria-label="Your trips" aria-busy={trips.isFetching}>
        {trips.isPending && <LoadingBlocks label="Loading trips" />}
        {trips.isError && (
          <LoadError title="Could not load the trips" error={trips.error} onRetry={() => void trips.refetch()} />
        )}
        {trips.data && trips.data.length === 0 && (
          <EmptyState title="No trips yet" text="Create your company's first tour: its route, schedule, seats and price.">
            {createButton}
          </EmptyState>
        )}
        {trips.data && trips.data.length > 0 && (
          <ul className="mt-6 grid gap-6 sm:grid-cols-2 xl:grid-cols-3">
            {trips.data.map((trip) => (
              <li key={trip.id} className="flex">
                <TripCard trip={trip} />
              </li>
            ))}
          </ul>
        )}
      </section>

      <Dialog open={creating} size="lg" title="Create a trip" onClose={() => setCreating(false)}>
        {creating && hubs.isError && (
          <LoadError title="Could not load your hubs" error={hubs.error} onRetry={() => void hubs.refetch()} />
        )}
        {creating && hubs.data && (
          <TripForm
            hubs={hubs.data}
            onCancel={() => setCreating(false)}
            onSaved={(saved) => {
              setSavedMessage(
                `${saved.title} was created. It is hidden from tourists until it has a vehicle and a driver.`,
              )
              setCreating(false)
            }}
          />
        )}
      </Dialog>
    </div>
  )
}
