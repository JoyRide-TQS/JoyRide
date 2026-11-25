import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { Dialog } from '../../components/operator/Dialog'
import { HubForm } from '../../components/operator/HubForm'
import { TripsOutsideHoursNotice } from '../../components/operator/TripsOutsideHoursNotice'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { primaryButton, secondaryButton, wholeCardLink } from '../../components/operator/ui'
import { PinIcon, VehicleIcon } from '../../components/tourist/icons'
import { hubKeys, listHubs } from '../../services/hubs'
import { listVehicles, vehicleKeys } from '../../services/vehicles'
import type { Hub, TripOutsideHours } from '../../types/operator'

/** The form is closed, registers a new hub, or edits one. */
type Editing = { mode: 'closed' } | { mode: 'create' } | { mode: 'edit'; hub: Hub }

/**
 * The hubs of the operator's company (SCRUM-50): where they are, their opening hours and how many vehicles they
 * hold. The operator registers new hubs and edits them in a form on top of the page; a card opens the hub's page.
 */
export function HubsPage() {
  const [editing, setEditing] = useState<Editing>({ mode: 'closed' })
  const [savedMessage, setSavedMessage] = useState<string | null>(null)
  const [outsideHours, setOutsideHours] = useState<TripOutsideHours[]>([])

  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  // Only to show how full each hub is; the hubs still show if the fleet cannot be loaded
  const vehicles = useQuery({ queryKey: vehicleKeys.all, queryFn: ({ signal }) => listVehicles(signal) })

  function vehiclesIn(hub: Hub): number | undefined {
    return vehicles.data?.filter((vehicle) => vehicle.hubId === hub.id).length
  }

  const close = () => setEditing({ mode: 'closed' })

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Hubs">
        {hubs.data && hubs.data.length > 0 && (
          <button type="button" className={primaryButton} onClick={() => setEditing({ mode: 'create' })}>
            Register hub
          </button>
        )}
      </PageHeader>
      <p className="mt-3 max-w-2xl text-gray-600">
        The places where your company's trips start and its vehicles are kept.
      </p>

      {savedMessage && (
        <Notice tone="success" onDismiss={() => setSavedMessage(null)}>
          {savedMessage}
        </Notice>
      )}
      {outsideHours.length > 0 && (
        <TripsOutsideHoursNotice trips={outsideHours} onDismiss={() => setOutsideHours([])} />
      )}

      <section aria-label="Your hubs" aria-busy={hubs.isFetching}>
        {hubs.isPending && <LoadingBlocks label="Loading hubs" />}
        {hubs.isError && (
          <LoadError title="Could not load the hubs" error={hubs.error} onRetry={() => void hubs.refetch()} />
        )}
        {hubs.data && hubs.data.length === 0 && (
          <EmptyState title="No hubs yet" text="Register your first hub to start adding vehicles and trips to it.">
            <button type="button" className={primaryButton} onClick={() => setEditing({ mode: 'create' })}>
              Register hub
            </button>
          </EmptyState>
        )}
        {hubs.data && hubs.data.length > 0 && (
          <ul className="mt-6 grid gap-6 sm:grid-cols-2 xl:grid-cols-3">
            {hubs.data.map((hub) => (
              <li key={hub.id} className="flex">
                <HubCard hub={hub} vehicleCount={vehiclesIn(hub)} onEdit={() => setEditing({ mode: 'edit', hub })} />
              </li>
            ))}
          </ul>
        )}
      </section>

      <Dialog
        open={editing.mode !== 'closed'}
        size="lg"
        title={editing.mode === 'edit' ? `Edit ${editing.hub.name}` : 'Register a hub'}
        onClose={close}
      >
        {editing.mode !== 'closed' && (
          <HubForm
            // A new form (empty errors and values) for each hub
            key={editing.mode === 'edit' ? editing.hub.id : 'new'}
            hub={editing.mode === 'edit' ? editing.hub : undefined}
            onCancel={close}
            onSaved={(saved) => {
              setSavedMessage(editing.mode === 'edit' ? `${saved.name} was updated.` : `${saved.name} was registered.`)
              setOutsideHours(saved.scheduledTripsOutsideHours ?? [])
              close()
            }}
          />
        )}
      </Dialog>
    </div>
  )
}

function HubCard({ hub, vehicleCount, onEdit }: { hub: Hub; vehicleCount?: number; onEdit: () => void }) {
  const fill = vehicleCount === undefined ? 0 : Math.min(100, (vehicleCount / hub.maxVehicles) * 100)
  const full = vehicleCount !== undefined && vehicleCount >= hub.maxVehicles

  return (
    <article className="relative flex w-full flex-col overflow-hidden border border-gray-200 bg-white transition-shadow hover:shadow-lg">
      {/* The logo's slanted stripes, as on the trip cards */}
      <div aria-hidden="true" className="absolute top-0 right-5 flex h-10 gap-1.5">
        <span className="h-full w-2 -skew-x-[20deg] bg-brand-yellow" />
        <span className="h-full w-3 -skew-x-[20deg] bg-brand-orange" />
        <span className="h-full w-2 -skew-x-[20deg] bg-brand-navy" />
      </div>

      <div className="flex flex-1 flex-col p-5">
        <h2 className="pr-20 text-lg leading-snug font-semibold text-brand-navy">
          <Link to="/operator/hubs/$hubId" params={{ hubId: hub.id }} className={wholeCardLink}>
            {hub.name}
          </Link>
        </h2>
        <p className="mt-3 flex items-start gap-2 text-sm text-gray-600">
          <PinIcon className="mt-0.5 h-4 w-4 shrink-0" />
          <span>{hub.address}</span>
        </p>

        <div className="mt-auto pt-5">
          <div className="flex items-center justify-between gap-3 text-sm">
            <span className="flex items-center gap-2 text-gray-600">
              <VehicleIcon className="h-4 w-4" />
              {vehicleCount === undefined ? (
                <span>Up to {hub.maxVehicles} vehicles</span>
              ) : (
                <span>
                  <span className={`font-semibold ${full ? 'text-brand-orange' : 'text-brand-navy'}`}>
                    {vehicleCount}
                  </span>{' '}
                  of {hub.maxVehicles} vehicles
                </span>
              )}
            </span>
            {/* Above the card's link, which covers the whole card */}
            <button
              type="button"
              onClick={onEdit}
              className={`${secondaryButton} relative z-10`}
              aria-label={`Edit ${hub.name}`}
            >
              Edit
            </button>
          </div>
          {vehicleCount !== undefined && (
            <div
              role="meter"
              aria-label={`Vehicles in ${hub.name}`}
              aria-valuemin={0}
              aria-valuemax={hub.maxVehicles}
              aria-valuenow={vehicleCount}
              className="mt-3 h-1.5 bg-gray-100"
            >
              <div className={`h-full ${full ? 'bg-brand-orange' : 'bg-brand-navy'}`} style={{ width: `${fill}%` }} />
            </div>
          )}
        </div>
      </div>
    </article>
  )
}
