import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { BackLink, DetailRow, DetailsError, LoadingDetails } from '../../components/operator/DetailParts'
import { Dialog } from '../../components/operator/Dialog'
import { LoadError, Notice } from '../../components/operator/PageParts'
import { AssignTripDialog } from '../../components/operator/trips/AssignTripDialog'
import { CancelTripDialog } from '../../components/operator/trips/CancelTripDialog'
import { RoutePreview } from '../../components/operator/trips/RoutePreview'
import { TripForm } from '../../components/operator/trips/TripForm'
import { secondaryButton } from '../../components/operator/ui'
import { CourseList, StateTag, VisibilityTag } from '../../components/operator/trips/TripParts'
import { companyTripKeys, getCompanyTrip } from '../../services/companyTrips'
import { hubKeys, listHubs } from '../../services/hubs'
import type { CompanyTrip } from '../../types/operator'
import { visibilityReason } from '../../utils/companyTrip'
import { formatDuration, formatLongDay, formatPrice, formatTime, isoDay, seatsLabel } from '../../utils/tripFormat'

const route = getRouteApi('/operator/trips_/$tripId')

/**
 * A trip of the operator's company on its own page (SCRUM-54), opened from the list of trips: its course on a map
 * and stop by stop, its schedule in Portuguese time, seats and price, and its vehicle and driver, which decide
 * whether tourists see it (AC9). A scheduled trip can be edited or cancelled from here (SCRUM-55), and given a vehicle
 * and a driver, or have them replaced (SCRUM-56).
 */
export function TripDetailsPage() {
  const { tripId } = route.useParams()
  const trip = useQuery({ queryKey: companyTripKeys.detail(tripId), queryFn: ({ signal }) => getCompanyTrip(tripId, signal) })

  return (
    <div className="mx-auto max-w-[100rem] px-6 pt-8 pb-16 lg:px-16">
      <BackLink to="/operator/trips">Back to trips</BackLink>
      {trip.isPending && <LoadingDetails label="Loading the trip" />}
      {trip.isError && <DetailsError what="Trip" error={trip.error} onRetry={() => void trip.refetch()} />}
      {trip.data && <TripView trip={trip.data} />}
    </div>
  )
}

function TripView({ trip }: { trip: CompanyTrip }) {
  const [editing, setEditing] = useState(false)
  const [cancelling, setCancelling] = useState(false)
  const [assigning, setAssigning] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  // Only a scheduled trip can be changed, cancelled (SCRUM-55 AC10) or assigned (SCRUM-56 AC10)
  const changeable = trip.state === 'SCHEDULED'
  const nextDay = isoDay(trip.scheduledEnd) !== isoDay(trip.scheduledStart)
  const course = trip.route.map((stop) => stop.name).join(' → ')

  return (
    <article className="mt-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <StateTag state={trip.state} />
            <VisibilityTag trip={trip} />
          </div>
          <h1 className="mt-3 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">{trip.title}</h1>
        </div>
        {changeable && (
          <div className="flex flex-wrap gap-3">
            <button
              type="button"
              className={secondaryButton}
              onClick={() => {
                setMessage(null)
                setEditing(true)
              }}
              disabled={hubs.isPending}
            >
              Edit trip
            </button>
            <button
              type="button"
              className={`${secondaryButton} border-red-300 text-red-700 hover:bg-red-50`}
              onClick={() => {
                setMessage(null)
                setCancelling(true)
              }}
            >
              Cancel trip
            </button>
          </div>
        )}
      </div>
      {message && (
        <Notice tone="success" onDismiss={() => setMessage(null)}>
          {message}
        </Notice>
      )}
      <p className="mt-2 text-gray-600">
        From{' '}
        <Link
          to="/operator/hubs/$hubId"
          params={{ hubId: trip.hubId }}
          className="font-medium text-brand-navy underline underline-offset-2 hover:text-brand-orange"
        >
          {trip.hubName}
        </Link>
      </p>

      <div className="mt-8 grid gap-8 md:grid-cols-12 md:gap-10">
        <section aria-label="Course" className="md:col-span-7">
          <div className="overflow-hidden border border-gray-200">
            <RoutePreview
              stops={trip.route}
              label={course ? `Map of the route: ${course}` : 'No route'}
              interactive
              height="h-96"
            />
          </div>
          <h2 className="mt-6 text-lg font-semibold text-brand-navy">Course</h2>
          <CourseList stops={trip.route} showAll showCoordinates />
        </section>

        <aside className="space-y-6 md:col-span-5">
          <section aria-labelledby="trip-when" className="border border-gray-200 bg-white p-6">
            <h2 id="trip-when" className="text-lg font-semibold text-brand-navy">
              When
            </h2>
            <dl className="mt-2 divide-y divide-gray-100">
              <DetailRow label="Day">{formatLongDay(trip.scheduledStart)}</DetailRow>
              <DetailRow label="Time">
                {formatTime(trip.scheduledStart)}–{formatTime(trip.scheduledEnd)}
                {nextDay && ' (next day)'}
              </DetailRow>
              <DetailRow label="Duration">{formatDuration(trip.durationMinutes)}</DetailRow>
            </dl>
            <p className="mt-2 text-xs text-gray-500">Times are in Portuguese time.</p>
          </section>

          <section aria-labelledby="trip-seats" className="border border-gray-200 bg-white p-6">
            <h2 id="trip-seats" className="text-lg font-semibold text-brand-navy">
              Seats and price
            </h2>
            <dl className="mt-2 divide-y divide-gray-100">
              <DetailRow label="Capacity">{seatsLabel(trip.capacity)}</DetailRow>
              <DetailRow label="Price per seat">{formatPrice(trip.pricePerSeat)}</DetailRow>
              <DetailRow label="Full trip">{formatPrice(trip.pricePerSeat * trip.capacity)}</DetailRow>
            </dl>
          </section>

          <section aria-labelledby="trip-crew" className="border border-gray-200 bg-white p-6">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 id="trip-crew" className="text-lg font-semibold text-brand-navy">
                Vehicle and driver
              </h2>
              {changeable && (
                <button
                  type="button"
                  className={secondaryButton}
                  onClick={() => {
                    setMessage(null)
                    setAssigning(true)
                  }}
                >
                  {trip.vehicleId || trip.driverId ? 'Change' : 'Assign'}
                </button>
              )}
            </div>
            <dl className="mt-2 divide-y divide-gray-100">
              <DetailRow label="Vehicle">
                {trip.vehicleId ? (trip.vehicleCode ?? 'Assigned') : <span className="text-gray-400">Not assigned</span>}
              </DetailRow>
              <DetailRow label="Driver">
                {trip.driverId ? (trip.driverName ?? 'Assigned') : <span className="text-gray-400">Not assigned</span>}
              </DetailRow>
            </dl>
            <p
              className={`mt-3 px-4 py-3 text-sm ${
                trip.visibleToTourists ? 'bg-emerald-50 text-emerald-800' : 'bg-brand-yellow/15 text-brand-navy'
              }`}
            >
              {trip.visibleToTourists
                ? 'Tourists can find and book this trip.'
                : `Tourists don't see this trip yet: it ${visibilityReason(trip)}.`}
            </p>
          </section>
        </aside>
      </div>

      <Dialog open={editing} size="lg" title={`Edit ${trip.title}`} onClose={() => setEditing(false)}>
        {editing && hubs.isError && (
          <LoadError title="Could not load your hubs" error={hubs.error} onRetry={() => void hubs.refetch()} />
        )}
        {editing && hubs.data && (
          <TripForm
            hubs={hubs.data}
            trip={trip}
            onCancel={() => setEditing(false)}
            onSaved={(saved) => {
              const moved = saved.scheduledStart !== trip.scheduledStart || saved.scheduledEnd !== trip.scheduledEnd
              setMessage(
                moved
                  ? `${saved.title} was updated. The tourists who booked it were told about the new schedule.`
                  : `${saved.title} was updated.`,
              )
              setEditing(false)
            }}
          />
        )}
      </Dialog>

      <AssignTripDialog
        trip={trip}
        open={assigning}
        onClose={() => setAssigning(false)}
        onAssigned={(assigned) => {
          setMessage(
            assigned.visibleToTourists
              ? `${assigned.title} now has ${assigned.vehicleCode} and ${assigned.driverName}: tourists can find it.`
              : `${assigned.title} was updated. Tourists see it once it has both a vehicle and a driver.`,
          )
          setAssigning(false)
        }}
      />

      <CancelTripDialog
        trip={trip}
        open={cancelling}
        onClose={() => setCancelling(false)}
        onCancelled={(cancelled) => {
          setMessage(`${cancelled.title} was cancelled. Its bookings were cancelled and the tourists notified.`)
          setCancelling(false)
        }}
      />
    </article>
  )
}
