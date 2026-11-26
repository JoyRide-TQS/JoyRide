import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { BackLink, DetailRow, DetailsError, LoadingDetails } from '../../components/operator/DetailParts'
import { Dialog } from '../../components/operator/Dialog'
import { HubForm } from '../../components/operator/HubForm'
import { TripsOutsideHoursNotice } from '../../components/operator/TripsOutsideHoursNotice'
import { Notice } from '../../components/operator/PageParts'
import { RoutePreview } from '../../components/operator/trips/RoutePreview'
import { StateTag } from '../../components/operator/trips/TripParts'
import { secondaryButton } from '../../components/operator/ui'
import { companyTripKeys, listCompanyTrips } from '../../services/companyTrips'
import { getHub, hubKeys } from '../../services/hubs'
import { listVehicles, vehicleKeys } from '../../services/vehicles'
import type { Hub, TripOutsideHours } from '../../types/operator'
import { scheduleText } from '../../utils/companyTrip'
import { openingHoursText } from '../../utils/hub'
import { STATE_BADGES, STATE_LABELS } from '../../utils/vehicleStates'

const route = getRouteApi('/operator/hubs_/$hubId')

/**
 * A hub of the operator's company on its own page (SCRUM-50), opened from the list of hubs: where it is, its opening
 * hours, how full it is, the vehicles it stores and the trips leaving from it (SCRUM-54). It can be edited from here.
 */
export function HubDetailsPage() {
  const { hubId } = route.useParams()
  const hub = useQuery({ queryKey: hubKeys.detail(hubId), queryFn: ({ signal }) => getHub(hubId, signal) })

  return (
    <div className="mx-auto max-w-[100rem] px-6 pt-8 pb-16 lg:px-16">
      <BackLink to="/operator/hubs">Back to hubs</BackLink>
      {hub.isPending && <LoadingDetails label="Loading the hub" />}
      {hub.isError && <DetailsError what="Hub" error={hub.error} onRetry={() => void hub.refetch()} />}
      {hub.data && <HubView hub={hub.data} />}
    </div>
  )
}

function HubView({ hub }: { hub: Hub }) {
  const [editing, setEditing] = useState(false)
  const [savedMessage, setSavedMessage] = useState<string | null>(null)
  const [outsideHours, setOutsideHours] = useState<TripOutsideHours[]>([])
  const vehicles = useQuery({ queryKey: vehicleKeys.all, queryFn: ({ signal }) => listVehicles(signal) })
  const trips = useQuery({ queryKey: companyTripKeys.all, queryFn: ({ signal }) => listCompanyTrips(signal) })
  const stored = vehicles.data?.filter((vehicle) => vehicle.hubId === hub.id)
  const leaving = trips.data?.filter((trip) => trip.hubId === hub.id)
  const full = stored !== undefined && stored.length >= hub.maxVehicles
  const fill = stored === undefined ? 0 : Math.min(100, (stored.length / hub.maxVehicles) * 100)

  return (
    <article className="mt-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">{hub.name}</h1>
          <p className="mt-2 text-gray-600">{hub.address}</p>
        </div>
        <button type="button" className={secondaryButton} onClick={() => setEditing(true)}>
          Edit hub
        </button>
      </div>

      {savedMessage && (
        <Notice tone="success" onDismiss={() => setSavedMessage(null)}>
          {savedMessage}
        </Notice>
      )}
      {outsideHours.length > 0 && (
        <TripsOutsideHoursNotice trips={outsideHours} onDismiss={() => setOutsideHours([])} />
      )}

      <div className="mt-8 grid gap-8 md:grid-cols-12 md:gap-10">
        <section aria-label="Location" className="md:col-span-7">
          <div className="overflow-hidden border border-gray-200">
            <RoutePreview
              stops={[{ name: hub.name, latitude: hub.latitude, longitude: hub.longitude }]}
              label={`Map of ${hub.name}, ${hub.address}`}
              interactive
              place
              height="h-96"
            />
          </div>

          <h2 className="mt-8 text-lg font-semibold text-brand-navy">Trips leaving from here</h2>
          {trips.isError && <p className="mt-2 text-sm text-red-700">Could not load the trips.</p>}
          {leaving && leaving.length === 0 && <p className="mt-2 text-sm text-gray-500">No trips leave from this hub.</p>}
          {leaving && leaving.length > 0 && (
            <ul className="mt-3 divide-y divide-gray-100 border border-gray-200 bg-white">
              {leaving.map((trip) => (
                <li key={trip.id} className="relative flex flex-wrap items-center justify-between gap-3 px-5 py-3 hover:bg-gray-50">
                  <span>
                    <Link
                      to="/operator/trips/$tripId"
                      params={{ tripId: trip.id }}
                      className="font-medium text-brand-navy after:absolute after:inset-0 focus-visible:outline-2 focus-visible:outline-brand-navy"
                    >
                      {trip.title}
                    </Link>
                    <span className="block text-sm text-gray-500">{scheduleText(trip)}</span>
                  </span>
                  <StateTag state={trip.state} />
                </li>
              ))}
            </ul>
          )}
        </section>

        <aside className="space-y-6 md:col-span-5">
          <section aria-labelledby="hub-details" className="border border-gray-200 bg-white p-6">
            <h2 id="hub-details" className="text-lg font-semibold text-brand-navy">
              Details
            </h2>
            <dl className="mt-2 divide-y divide-gray-100">
              <DetailRow label="Opening hours">{openingHoursText(hub)}</DetailRow>
              <DetailRow label="Coordinates">
                {hub.latitude.toFixed(5)}, {hub.longitude.toFixed(5)}
              </DetailRow>
              <DetailRow label="Maximum vehicles">{hub.maxVehicles}</DetailRow>
            </dl>
            <p className="mt-2 text-xs text-gray-500">Times are in Portuguese time.</p>
          </section>

          <section aria-labelledby="hub-vehicles" className="border border-gray-200 bg-white p-6">
            <h2 id="hub-vehicles" className="text-lg font-semibold text-brand-navy">
              Vehicles
            </h2>
            {vehicles.isError && <p className="mt-2 text-sm text-red-700">Could not load the vehicles.</p>}
            {stored && (
              <>
                <p className="mt-2 text-sm text-gray-600">
                  <span className={`font-semibold ${full ? 'text-brand-orange' : 'text-brand-navy'}`}>
                    {stored.length}
                  </span>{' '}
                  of {hub.maxVehicles} places taken
                </p>
                <div
                  role="meter"
                  aria-label={`Vehicles in ${hub.name}`}
                  aria-valuemin={0}
                  aria-valuemax={hub.maxVehicles}
                  aria-valuenow={stored.length}
                  className="mt-2 h-1.5 bg-gray-100"
                >
                  <div className={`h-full ${full ? 'bg-brand-orange' : 'bg-brand-navy'}`} style={{ width: `${fill}%` }} />
                </div>
                {stored.length === 0 ? (
                  <p className="mt-4 text-sm text-gray-500">No vehicles are kept here yet.</p>
                ) : (
                  <ul className="mt-4 divide-y divide-gray-100">
                    {stored.map((vehicle) => (
                      <li key={vehicle.id} className="flex items-center justify-between gap-3 py-2.5 text-sm">
                        <span>
                          <span className="font-medium text-brand-navy">{vehicle.code}</span>
                          {vehicle.description && (
                            <span className="block text-xs text-gray-500">{vehicle.description}</span>
                          )}
                        </span>
                        <span className={`px-2.5 py-1 text-xs font-semibold ${STATE_BADGES[vehicle.state]}`}>
                          {STATE_LABELS[vehicle.state]}
                        </span>
                      </li>
                    ))}
                  </ul>
                )}
              </>
            )}
          </section>
        </aside>
      </div>

      <Dialog open={editing} size="lg" title={`Edit ${hub.name}`} onClose={() => setEditing(false)}>
        {editing && (
          <HubForm
            hub={hub}
            onCancel={() => setEditing(false)}
            onSaved={(saved) => {
              setSavedMessage(`${saved.name} was updated.`)
              setOutsideHours(saved.scheduledTripsOutsideHours ?? [])
              setEditing(false)
            }}
          />
        )}
      </Dialog>
    </article>
  )
}
