import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { Dialog } from '../../components/operator/Dialog'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { errorMessage, primaryButton } from '../../components/operator/ui'
import { RegisterVehicleButton } from '../../components/operator/vehicles/RegisterVehicleButton'
import { RetireVehicleDialog } from '../../components/operator/vehicles/RetireVehicleDialog'
import { VehicleForm } from '../../components/operator/vehicles/VehicleForm'
import { VehicleStateFilter } from '../../components/operator/vehicles/VehicleStateFilter'
import { VehicleTable } from '../../components/operator/vehicles/VehicleTable'
import { companyTripKeys } from '../../services/companyTrips'
import { hubKeys, listHubs } from '../../services/hubs'
import { changeVehicleState, listVehicles, vehicleKeys } from '../../services/vehicles'
import type { Vehicle, VehicleState } from '../../types/operator'
import { STATE_LABELS, type VehicleAction } from '../../utils/vehicleStates'

const route = getRouteApi('/operator/vehicles')

/** The states that take a vehicle off its scheduled trips (SCRUM-56). */
const OUT_OF_SERVICE: VehicleState[] = ['INACTIVE', 'UNDER_MAINTENANCE', 'RETIRED']

type Message = { tone: 'error' | 'success'; text: string }

/** The form is closed, registers a new vehicle, or edits one. */
type Editing = { mode: 'closed' } | { mode: 'create' } | { mode: 'edit'; vehicle: Vehicle }

/**
 * The fleet of the operator's company (SCRUM-51): every vehicle with its hub, energy level and state, filtered by
 * state (kept in the URL, /operator/vehicles?state=INACTIVE). The operator activates, deactivates, sends to
 * maintenance and retires vehicles; the backend checks each change against the vehicle lifecycle. They also register
 * vehicles and edit them in a form on top of the page (SCRUM-52); a retired vehicle can't be edited.
 */
export function VehiclesPage() {
  const { state: stateFilter } = route.useSearch()
  const navigate = route.useNavigate()
  const queryClient = useQueryClient()
  const [message, setMessage] = useState<Message | null>(null)
  const [retiring, setRetiring] = useState<Vehicle | null>(null)
  const [editing, setEditing] = useState<Editing>({ mode: 'closed' })

  const vehicles = useQuery({ queryKey: vehicleKeys.all, queryFn: ({ signal }) => listVehicles(signal) })
  // For the hub names (without them the column shows a dash) and the form's choice of hub
  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  const hubNames = new Map(hubs.data?.map((hub) => [hub.id, hub.name]))
  const vehicleCounts = new Map<string, number>()
  for (const vehicle of vehicles.data ?? []) {
    if (vehicle.hubId) vehicleCounts.set(vehicle.hubId, (vehicleCounts.get(vehicle.hubId) ?? 0) + 1)
  }

  const change = useMutation({
    mutationFn: ({ vehicle, target }: { vehicle: Vehicle; target: VehicleState }) =>
      changeVehicleState(vehicle.id, target),
    onSuccess: (updated, { vehicle }) => {
      queryClient.setQueryData<Vehicle[]>(vehicleKeys.all, (current) =>
        current?.map((candidate) => (candidate.id === updated.id ? updated : candidate)),
      )
      // A vehicle out of service leaves its scheduled trips (SCRUM-56); only a reserved one had any
      const leftTrips = vehicle.state === 'RESERVED' && OUT_OF_SERVICE.includes(updated.state)
      if (leftTrips) void queryClient.invalidateQueries({ queryKey: companyTripKeys.all })
      setMessage({
        tone: 'success',
        text:
          `${updated.code} is now ${STATE_LABELS[updated.state].toLowerCase()}.` +
          (leftTrips
            ? ' Its scheduled trips no longer have a vehicle: assign another one to each, so tourists can book them.'
            : ''),
      })
    },
    onError: (error, { vehicle }) => {
      setMessage({
        tone: 'error',
        text: `${vehicle.code}: ${errorMessage(error, 'Could not change the state. Check your connection.')}`,
      })
    },
    // Another operator of the company may have changed it in the meantime
    onSettled: () => queryClient.invalidateQueries({ queryKey: vehicleKeys.all }),
  })

  function changeState(vehicle: Vehicle, target: VehicleState) {
    setMessage(null)
    change.mutate({ vehicle, target })
  }

  function run(vehicle: Vehicle, action: VehicleAction) {
    if (action.confirm) setRetiring(vehicle)
    else changeState(vehicle, action.target)
  }

  function openForm(next: Editing) {
    setMessage(null)
    setEditing(next)
  }

  const closeForm = () => setEditing({ mode: 'closed' })

  function setStateFilter(state: VehicleState | undefined) {
    void navigate({ search: state ? { state } : {} })
  }

  const all = vehicles.data ?? []
  const shown = stateFilter ? all.filter((vehicle) => vehicle.state === stateFilter) : all
  const startRegistering = () => openForm({ mode: 'create' })

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Vehicles">
        {all.length > 0 && <RegisterVehicleButton hubs={hubs.data} onClick={startRegistering} />}
      </PageHeader>

      {message && (
        <Notice tone={message.tone} onDismiss={() => setMessage(null)}>
          {message.text}
        </Notice>
      )}

      {vehicles.isPending && <LoadingBlocks label="Loading vehicles" />}
      {vehicles.isError && (
        <LoadError title="Could not load the vehicles" error={vehicles.error} onRetry={() => void vehicles.refetch()} />
      )}
      {vehicles.data && vehicles.data.length === 0 && (
        <EmptyState title="No vehicles yet" text="Register your company's vehicles to start offering trips with them.">
          <RegisterVehicleButton hubs={hubs.data} onClick={startRegistering} />
        </EmptyState>
      )}

      {all.length > 0 && (
        <>
          <VehicleStateFilter vehicles={all} selected={stateFilter} onSelect={setStateFilter} />
          {shown.length === 0 ? (
            <EmptyState title={`No ${STATE_LABELS[stateFilter!].toLowerCase()} vehicles`}>
              <button type="button" className={primaryButton} onClick={() => setStateFilter(undefined)}>
                Show all vehicles
              </button>
            </EmptyState>
          ) : (
            <VehicleTable
              vehicles={shown}
              hubNames={hubNames}
              pendingId={change.isPending ? change.variables.vehicle.id : undefined}
              busy={vehicles.isFetching}
              onAction={run}
              onEdit={(vehicle) => openForm({ mode: 'edit', vehicle })}
            />
          )}
        </>
      )}

      <Dialog
        open={editing.mode !== 'closed'}
        size="lg"
        title={editing.mode === 'edit' ? `Edit ${editing.vehicle.code}` : 'Register a vehicle'}
        onClose={closeForm}
      >
        {editing.mode !== 'closed' && (
          <VehicleForm
            // A new form (empty errors and values) for each vehicle
            key={editing.mode === 'edit' ? editing.vehicle.id : 'new'}
            hubs={hubs.data ?? []}
            vehicleCounts={vehicles.data ? vehicleCounts : undefined}
            vehicle={editing.mode === 'edit' ? editing.vehicle : undefined}
            onCancel={closeForm}
            onSaved={(saved) => {
              setMessage({
                tone: 'success',
                text:
                  editing.mode === 'edit'
                    ? `${saved.code} was updated.`
                    : `${saved.code} was registered. It is inactive until you activate it.`,
              })
              closeForm()
            }}
          />
        )}
      </Dialog>

      <RetireVehicleDialog
        vehicle={retiring}
        onCancel={() => setRetiring(null)}
        onConfirm={(vehicle) => {
          setRetiring(null)
          changeState(vehicle, 'RETIRED')
        }}
      />
    </div>
  )
}
