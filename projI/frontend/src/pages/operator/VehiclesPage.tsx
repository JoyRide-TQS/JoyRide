import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { Dialog } from '../../components/shared/Dialog'
import { OpenTicketForm } from '../../components/operator/maintenance/OpenTicketForm'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/shared/PageParts'
import { primaryButton } from '../../components/shared/ui'
import { RegisterVehicleButton } from '../../components/operator/vehicles/RegisterVehicleButton'
import { RetireVehicleDialog } from '../../components/operator/vehicles/RetireVehicleDialog'
import { VehicleForm } from '../../components/operator/vehicles/VehicleForm'
import { VehicleStateFilter } from '../../components/operator/vehicles/VehicleStateFilter'
import { VehicleTable } from '../../components/operator/vehicles/VehicleTable'
import { useProblemReports } from '../../hooks/useProblemReports'
import { companyTripKeys } from '../../services/companyTrips'
import { hubKeys, listHubs } from '../../services/hubs'
import { changeVehicleState, listVehicles, vehicleKeys } from '../../services/vehicles'
import type { Vehicle, VehicleState } from '../../types/operator'
import { formatDeadline } from '../../utils/maintenance'
import { STATE_LABELS, type VehicleAction } from '../../utils/vehicleStates'
import { apiErrorMessage } from '../../services/ApiError'

const route = getRouteApi('/operator/vehicles')

/** The states set by hand that take a vehicle off its scheduled trips (SCRUM-56); a ticket does it too (SCRUM-66). */
const OUT_OF_SERVICE: VehicleState[] = ['INACTIVE', 'RETIRED']

type Message = { tone: 'error' | 'success'; text: string }

/** A vehicle in the fleet that has never reported: the simulator is about to start sending its telemetry. */
function awaitsTelemetry(vehicle: Vehicle) {
  return vehicle.state !== 'RETIRED' && vehicle.lastTelemetryAt === null
}

/** The form is closed, registers a new vehicle, or edits one. */
type Editing = { mode: 'closed' } | { mode: 'create' } | { mode: 'edit'; vehicle: Vehicle }

/**
 * The fleet of the operator's company (SCRUM-51): every vehicle with its hub, energy level and state, filtered by
 * state (kept in the URL, /operator/vehicles?state=INACTIVE). The operator activates, deactivates and retires vehicles;
 * the backend checks each change against the vehicle lifecycle. A damaged vehicle goes into maintenance only by
 * opening a maintenance ticket for it (SCRUM-66). They also register
 * vehicles and edit them in a form on top of the page (SCRUM-52); a retired vehicle can't be edited. Opened from a
 * problem report (?report=<id>, SCRUM-65), it points out the report's vehicle and starts the ticket with what
 * the tourist wrote.
 */
export function VehiclesPage() {
  const { state: stateFilter, report: reportId } = route.useSearch()
  const navigate = route.useNavigate()
  const queryClient = useQueryClient()
  const [message, setMessage] = useState<Message | null>(null)
  const [retiring, setRetiring] = useState<Vehicle | null>(null)
  const [editing, setEditing] = useState<Editing>({ mode: 'closed' })
  const [ticketFor, setTicketFor] = useState<Vehicle | null>(null)

  // Asked again every 30 s: the telemetry keeps changing the energy levels and faults (SCRUM-264). Every 5 s while a
  // vehicle still waits for its first reading, so a new one shows its telemetry as soon as the simulator sends it
  const vehicles = useQuery({
    queryKey: vehicleKeys.all,
    queryFn: ({ signal }) => listVehicles(signal),
    refetchInterval: (query) => (query.state.data?.some(awaitsTelemetry) ? 5_000 : 30_000),
  })
  // For the hub names (without them the column shows a dash) and the form's choice of hub
  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  const hubNames = new Map(hubs.data?.map((hub) => [hub.id, hub.name]))
  const vehicleCounts = new Map<string, number>()
  for (const vehicle of vehicles.data ?? []) {
    if (vehicle.hubId) vehicleCounts.set(vehicle.hubId, (vehicleCounts.get(vehicle.hubId) ?? 0) + 1)
  }

  const { reports } = useProblemReports()
  const report = reports.find((candidate) => candidate.id === reportId)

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
        text: `${vehicle.code}: ${apiErrorMessage(error, 'Could not change the state. Check your connection.')}`,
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
    void navigate({ search: { state, report: reportId } })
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
              highlightedId={report?.vehicleId}
              busy={vehicles.isFetching}
              onAction={run}
              onEdit={(vehicle) => openForm({ mode: 'edit', vehicle })}
              onOpenTicket={(vehicle) => {
                setMessage(null)
                setTicketFor(vehicle)
              }}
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

      <Dialog
        open={ticketFor !== null}
        size="lg"
        title={`Open a maintenance ticket for ${ticketFor?.code ?? ''}`}
        onClose={() => setTicketFor(null)}
      >
        {ticketFor && (
          <OpenTicketForm
            key={ticketFor.id}
            vehicle={ticketFor}
            initialDescription={ticketFor.id === report?.vehicleId ? report.description : undefined}
            onCancel={() => setTicketFor(null)}
            onOpened={(ticket) => {
              setMessage({
                tone: 'success',
                text:
                  `Ticket opened: ${ticket.vehicleCode} is now in maintenance, due by ${formatDeadline(ticket.slaDeadline)}.` +
                  (ticketFor.state === 'RESERVED'
                    ? ' Its scheduled trips no longer have a vehicle: assign another one to each, so tourists can book them.'
                    : ''),
              })
              setTicketFor(null)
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
