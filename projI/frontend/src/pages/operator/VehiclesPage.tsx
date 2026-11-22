import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { Dialog } from '../../components/operator/Dialog'
import { VehicleForm } from '../../components/operator/VehicleForm'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { errorMessage, primaryButton, secondaryButton } from '../../components/operator/ui'
import { VehicleTypeIcon } from '../../components/tourist/icons'
import { hubKeys, listHubs } from '../../services/hubs'
import { changeVehicleState, listVehicles, vehicleKeys } from '../../services/vehicles'
import type { Hub, Vehicle, VehicleState } from '../../types/operator'
import { vehicleLabel } from '../../utils/tripFormat'
import { ENERGY_LABELS } from '../../utils/vehicleOptions'
import { STATE_BADGES, STATE_LABELS, VEHICLE_STATES, vehicleActions, type VehicleAction } from '../../utils/vehicleStates'

const route = getRouteApi('/operator/vehicles')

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
  const [confirming, setConfirming] = useState<{ vehicle: Vehicle; action: VehicleAction } | null>(null)
  const [editing, setEditing] = useState<Editing>({ mode: 'closed' })

  const vehicles = useQuery({ queryKey: vehicleKeys.all, queryFn: ({ signal }) => listVehicles(signal) })
  // For the hub names (without them the column shows a dash) and the form's choice of hub
  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  const hubNames = new Map(hubs.data?.map((hub) => [hub.id, hub.name]))
  const vehicleCounts = new Map<string, number>()
  for (const vehicle of vehicles.data ?? []) {
    if (vehicle.hubId) vehicleCounts.set(vehicle.hubId, (vehicleCounts.get(vehicle.hubId) ?? 0) + 1)
  }
  const closeForm = () => setEditing({ mode: 'closed' })
  const startRegistering = () => {
    setMessage(null)
    setEditing({ mode: 'create' })
  }

  const change = useMutation({
    mutationFn: ({ vehicle, target }: { vehicle: Vehicle; target: VehicleState }) =>
      changeVehicleState(vehicle.id, target),
    onSuccess: (updated) => {
      queryClient.setQueryData<Vehicle[]>(vehicleKeys.all, (current) =>
        current?.map((vehicle) => (vehicle.id === updated.id ? updated : vehicle)),
      )
      setMessage({ tone: 'success', text: `${updated.code} is now ${STATE_LABELS[updated.state].toLowerCase()}.` })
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

  function run(vehicle: Vehicle, action: VehicleAction) {
    if (action.confirm) {
      setConfirming({ vehicle, action })
      return
    }
    setMessage(null)
    change.mutate({ vehicle, target: action.target })
  }

  function setStateFilter(state: VehicleState | undefined) {
    void navigate({ search: state ? { state } : {} })
  }

  const all = vehicles.data ?? []
  const shown = stateFilter ? all.filter((vehicle) => vehicle.state === stateFilter) : all
  const pendingId = change.isPending ? change.variables.vehicle.id : undefined

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Vehicles">
        {vehicles.data && vehicles.data.length > 0 && <RegisterButton hubs={hubs.data} onClick={startRegistering} />}
      </PageHeader>
      <p className="mt-3 max-w-2xl text-gray-600">
        Your company's fleet. Register and edit vehicles, take them out of service, send them to maintenance and
        bring them back.
      </p>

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
          <RegisterButton hubs={hubs.data} onClick={startRegistering} />
        </EmptyState>
      )}

      {vehicles.data && vehicles.data.length > 0 && (
        <>
          <StateFilter vehicles={all} selected={stateFilter} onSelect={setStateFilter} />

          {shown.length === 0 ? (
            <EmptyState title={`No ${STATE_LABELS[stateFilter!].toLowerCase()} vehicles`}>
              <button type="button" className={primaryButton} onClick={() => setStateFilter(undefined)}>
                Show all vehicles
              </button>
            </EmptyState>
          ) : (
            <div className="mt-6 overflow-x-auto border border-gray-200 bg-white">
              <table className="w-full min-w-[60rem] text-left text-sm" aria-busy={vehicles.isFetching}>
                <thead className="border-b border-gray-200 bg-gray-50 text-xs font-semibold tracking-wide text-brand-navy uppercase">
                  <tr>
                    <th scope="col" className="px-5 py-3">Vehicle</th>
                    <th scope="col" className="px-5 py-3">Details</th>
                    <th scope="col" className="px-5 py-3">Hub</th>
                    <th scope="col" className="px-5 py-3">Energy</th>
                    <th scope="col" className="px-5 py-3">State</th>
                    <th scope="col" className="px-5 py-3 text-right">
                      <span className="sr-only">Actions</span>
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-gray-100">
                  {shown.map((vehicle) => (
                    <VehicleRow
                      key={vehicle.id}
                      vehicle={vehicle}
                      hubName={vehicle.hubId ? hubNames.get(vehicle.hubId) : undefined}
                      pending={pendingId === vehicle.id}
                      onAction={(action) => run(vehicle, action)}
                      onEdit={() => {
                        setMessage(null)
                        setEditing({ mode: 'edit', vehicle })
                      }}
                    />
                  ))}
                </tbody>
              </table>
            </div>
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

      <Dialog open={confirming !== null} title={`Retire ${confirming?.vehicle.code ?? ''}?`} onClose={() => setConfirming(null)}>
        <p className="text-gray-600">
          A retired vehicle leaves the fleet for good: it can't change state or be edited again.
        </p>
        <div className="mt-6 flex justify-end gap-3">
          <button type="button" className={secondaryButton} onClick={() => setConfirming(null)}>
            Cancel
          </button>
          <button
            type="button"
            className={primaryButton}
            onClick={() => {
              if (confirming) {
                setMessage(null)
                change.mutate({ vehicle: confirming.vehicle, target: confirming.action.target })
              }
              setConfirming(null)
            }}
          >
            Retire vehicle
          </button>
        </div>
      </Dialog>
    </div>
  )
}

/**
 * Opens the registration form. A vehicle is kept at a hub, so a company without hubs is sent to register one first;
 * while the hubs load, the button waits.
 */
function RegisterButton({ hubs, onClick }: { hubs?: Hub[]; onClick: () => void }) {
  if (hubs && hubs.length === 0) {
    return (
      <Link to="/operator/hubs" className={secondaryButton}>
        Register a hub first
      </Link>
    )
  }
  return (
    <button type="button" className={primaryButton} disabled={!hubs} onClick={onClick}>
      Register vehicle
    </button>
  )
}

/** "All" and one choice per state, with how many vehicles are in it; the selected one is navy. */
function StateFilter({
  vehicles,
  selected,
  onSelect,
}: {
  vehicles: Vehicle[]
  selected?: VehicleState
  onSelect: (state: VehicleState | undefined) => void
}) {
  const counts = new Map<VehicleState, number>()
  for (const vehicle of vehicles) counts.set(vehicle.state, (counts.get(vehicle.state) ?? 0) + 1)
  const choices: { state?: VehicleState; label: string; count: number }[] = [
    { label: 'All', count: vehicles.length },
    ...VEHICLE_STATES.filter((state) => counts.has(state) || state === selected).map((state) => ({
      state,
      label: STATE_LABELS[state],
      count: counts.get(state) ?? 0,
    })),
  ]

  return (
    <div role="group" aria-label="Filter by state" className="mt-8 flex flex-wrap gap-2">
      {choices.map((choice) => {
        const active = choice.state === selected
        return (
          <button
            key={choice.label}
            type="button"
            aria-pressed={active}
            onClick={() => onSelect(choice.state)}
            className={`clip-corners flex items-center gap-2 border px-3 py-1.5 text-sm font-medium ${
              active
                ? 'border-brand-navy bg-brand-navy text-white'
                : 'border-gray-300 bg-white text-brand-navy hover:bg-gray-50'
            }`}
          >
            {choice.label}
            <span className={`text-xs ${active ? 'text-white/75' : 'text-gray-500'}`}>{choice.count}</span>
          </button>
        )
      })}
    </div>
  )
}

function VehicleRow({
  vehicle,
  hubName,
  pending,
  onAction,
  onEdit,
}: {
  vehicle: Vehicle
  hubName?: string
  pending: boolean
  onAction: (action: VehicleAction) => void
  onEdit: () => void
}) {
  const actions = vehicleActions(vehicle)
  return (
    <tr className={vehicle.state === 'RETIRED' ? 'text-gray-400' : undefined}>
      <td className="px-5 py-4">
        <div className="flex items-center gap-3">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center bg-brand-yellow/25 text-brand-navy">
            {vehicle.type ? <VehicleTypeIcon type={vehicle.type} className="h-5 w-5" /> : null}
          </span>
          <span>
            <span className="block font-semibold text-brand-navy">{vehicle.code}</span>
            <span className="block text-gray-500">{vehicle.type ? vehicleLabel(vehicle.type) : 'No type'}</span>
            {vehicle.description && (
              <span className="block max-w-xs truncate text-xs text-gray-500" title={vehicle.description}>
                {vehicle.description}
              </span>
            )}
          </span>
        </div>
      </td>
      <td className="px-5 py-4 text-gray-600">
        <span className="block">{vehicle.seatCapacity === null ? '—' : seatsText(vehicle.seatCapacity)}</span>
        <span className="block text-xs text-gray-500">
          {[
            vehicle.energyType && ENERGY_LABELS[vehicle.energyType],
            vehicle.licenceCategory && licenceText(vehicle.licenceCategory),
          ]
            .filter(Boolean)
            .join(' · ') || 'No details'}
        </span>
      </td>
      <td className="px-5 py-4 text-gray-600">{hubName ?? '—'}</td>
      <td className="px-5 py-4">
        <EnergyLevel level={vehicle.energyLevel} />
      </td>
      <td className="px-5 py-4">
        <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${STATE_BADGES[vehicle.state]}`}>
          {STATE_LABELS[vehicle.state]}
        </span>
        {vehicle.state === 'UNDER_MAINTENANCE' && !vehicle.repairable && (
          <span className="mt-1 block text-xs text-gray-500">Not repairable</span>
        )}
      </td>
      <td className="px-5 py-4">
        <div className="flex flex-wrap justify-end gap-2">
          {actions.map((action) => (
            <button
              key={action.label}
              type="button"
              disabled={pending}
              onClick={() => onAction(action)}
              aria-label={`${action.label} ${vehicle.code}`}
              className={`${secondaryButton} px-3 py-1.5 text-xs`}
            >
              {action.label}
            </button>
          ))}
          {vehicle.state !== 'RETIRED' && (
            <button
              type="button"
              disabled={pending}
              onClick={onEdit}
              aria-label={`Edit ${vehicle.code}`}
              className={`${secondaryButton} px-3 py-1.5 text-xs`}
            >
              Edit
            </button>
          )}
          {vehicle.state === 'RETIRED' && <span className="text-xs text-gray-400">No changes possible</span>}
        </div>
      </td>
    </tr>
  )
}

function seatsText(seats: number): string {
  return seats === 1 ? '1 seat' : `${seats} seats`
}

/** "Licence D", or "Boat licence". */
function licenceText(category: NonNullable<Vehicle['licenceCategory']>): string {
  return category === 'BOAT' ? 'Boat licence' : `Licence ${category}`
}

/** The telemetry's last energy level, as a bar; orange below a quarter. */
function EnergyLevel({ level }: { level: number | null }) {
  if (level === null) return <span className="text-gray-400">No data</span>
  const percent = Math.max(0, Math.min(100, Math.round(level)))
  const low = percent < 25
  return (
    <div className="flex items-center gap-2">
      <div
        role="meter"
        aria-label="Energy level"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        className="h-1.5 w-20 bg-gray-100"
      >
        <div className={`h-full ${low ? 'bg-brand-orange' : 'bg-brand-navy'}`} style={{ width: `${percent}%` }} />
      </div>
      <span className={low ? 'font-medium text-brand-orange' : 'text-gray-600'}>{percent}%</span>
    </div>
  )
}
