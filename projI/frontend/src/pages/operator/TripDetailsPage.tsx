import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { BackLink, DetailsError, LoadingDetails } from '../../components/operator/DetailParts'
import { Dialog } from '../../components/shared/Dialog'
import { LoadError, Notice } from '../../components/shared/PageParts'
import { AssignTripDialog } from '../../components/operator/trips/AssignTripDialog'
import { CancelTripDialog } from '../../components/operator/trips/CancelTripDialog'
import { RoutePreview } from '../../components/shared/map/RoutePreview'
import { TripForm } from '../../components/operator/trips/TripForm'
import { TripActions, type TripPanel } from '../../components/operator/trips/TripActions'
import { TripCrewCard, TripSeatsCard, TripWhenCard } from '../../components/operator/trips/TripDetailCards'
import { TripTimesDialog, type TripTimesAction } from '../../components/operator/trips/TripTimesDialog'
import { CourseList, StateTag, VisibilityTag } from '../../components/operator/trips/TripParts'
import { companyTripKeys, getCompanyTrip } from '../../services/companyTrips'
import { hubKeys, listHubs } from '../../services/hubs'
import { listVehicles, vehicleKeys } from '../../services/vehicles'
import type { CompanyTrip } from '../../types/operator'
import { formatTime } from '../../utils/tripFormat'
import { TRIP_VEHICLE_REFRESH_MS, followsVehicle, tripVehiclePosition } from '../../utils/tripVehicle'
import { useNow } from '../../hooks/useNow'

const route = getRouteApi('/operator/trips_/$tripId')

/**
 * A trip of the operator's company on its own page (SCRUM-54), opened from the list of trips: its course on a map
 * and stop by stop, its schedule in Portuguese time, seats and price, and its vehicle and driver, which decide
 * whether tourists see it (AC9). A scheduled trip can be edited or cancelled from here (SCRUM-55), and given a vehicle
 * and a driver, or have them replaced (SCRUM-56). Once its time has come it is started and ended here, and its actual
 * times corrected while it runs or up to 24 hours after it ended (SCRUM-57). While it runs, the map also shows where
 * its vehicle is now (SCRUM-432).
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
  // The dialog open on top of the page, if any, and the message about the last change
  const [open, setOpen] = useState<TripPanel | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  const course = trip.route.map((stop) => stop.name).join(' → ')
  // While the trip runs, where its vehicle is now, from the fleet's telemetry (SCRUM-432)
  const following = followsVehicle(trip)
  const fleet = useQuery({
    queryKey: vehicleKeys.all,
    queryFn: ({ signal }) => listVehicles(signal),
    enabled: following,
    refetchInterval: following ? TRIP_VEHICLE_REFRESH_MS : false,
  })
  const vehicle = tripVehiclePosition(trip, fleet.data)
  const routeLabel = course ? `Map of the route: ${course}` : 'No route'
  // Kept current, so "Start trip" turns on by itself at the scheduled start (SCRUM-432)
  const now = new Date(useNow(15_000))
  const timesAction = open === 'start' || open === 'end' || open === 'correct' ? open : null

  function show(panel: TripPanel) {
    setMessage(null)
    setOpen(panel)
  }

  function done(text: string) {
    setMessage(text)
    setOpen(null)
  }

  const close = () => setOpen(null)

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
        <TripActions trip={trip} now={now} hubsLoading={hubs.isPending} onOpen={show} />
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
          className="font-medium text-brand-navy underline underline-offset-2 hover:text-brand-orange-dark"
        >
          {trip.hubName}
        </Link>
      </p>

      <div className="mt-8 grid gap-8 md:grid-cols-12 md:gap-10">
        <section aria-label="Course" className="md:col-span-7">
          <div className="overflow-hidden border border-gray-200">
            <RoutePreview
              stops={trip.route}
              label={vehicle ? `${routeLabel}, and where ${trip.vehicleCode} is now` : routeLabel}
              interactive
              height="h-96"
              vehicle={vehicle}
            />
          </div>
          {vehicle && (
            <p className="mt-2 text-sm text-gray-500">
              The vehicle marker shows where {trip.vehicleCode} is now, from its telemetry.
            </p>
          )}
          <h2 className="mt-6 text-lg font-semibold text-brand-navy">Course</h2>
          <CourseList stops={trip.route} showAll showCoordinates />
        </section>

        <aside className="space-y-6 md:col-span-5">
          <TripWhenCard trip={trip} now={now} />
          <TripSeatsCard trip={trip} />
          <TripCrewCard trip={trip} onAssign={() => show('assign')} />
        </aside>
      </div>

      <Dialog open={open === 'edit'} size="lg" title={`Edit ${trip.title}`} onClose={close}>
        {hubs.isError && (
          <LoadError title="Could not load your hubs" error={hubs.error} onRetry={() => void hubs.refetch()} />
        )}
        {hubs.data && (
          <TripForm
            hubs={hubs.data}
            trip={trip}
            onCancel={close}
            onSaved={(saved) => {
              const moved = saved.scheduledStart !== trip.scheduledStart || saved.scheduledEnd !== trip.scheduledEnd
              done(
                moved
                  ? `${saved.title} was updated. The tourists who booked it were told about the new schedule.`
                  : `${saved.title} was updated.`,
              )
            }}
          />
        )}
      </Dialog>

      <AssignTripDialog
        trip={trip}
        open={open === 'assign'}
        onClose={close}
        onAssigned={(assigned) =>
          done(
            assigned.visibleToTourists
              ? `${assigned.title} now has ${assigned.vehicleCode} and ${assigned.driverName}: tourists can find it.`
              : `${assigned.title} was updated. Tourists see it once it has both a vehicle and a driver.`,
          )
        }
      />

      <TripTimesDialog
        trip={trip}
        action={timesAction}
        onClose={close}
        onDone={(saved, action) => done(doneMessage(saved, action))}
      />

      <CancelTripDialog
        trip={trip}
        open={open === 'cancel'}
        onClose={close}
        onCancelled={(cancelled) =>
          done(`${cancelled.title} was cancelled. Its bookings were cancelled and the tourists notified.`)
        }
      />
    </article>
  )
}

function doneMessage(trip: CompanyTrip, action: TripTimesAction): string {
  if (action === 'start')
    return `${trip.title} started at ${formatTime(trip.actualStart ?? '')}. ${trip.vehicleCode} is in use.`
  if (action === 'end')
    return `${trip.title} ended at ${formatTime(trip.actualEnd ?? '')}. Its vehicle and driver are free again.`
  return `The times of ${trip.title} were corrected. The tourists who booked it were notified.`
}
