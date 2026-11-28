import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  assignCompanyTrip,
  companyTripKeys,
  listAssignableDrivers,
  listAssignableVehicles,
} from '../../../services/companyTrips'
import { vehicleKeys } from '../../../services/vehicles'
import type { CompanyTrip, Driver, TripAssignmentInput, Vehicle } from '../../../types/operator'
import { licencesText, licenceText } from '../../../utils/licence'
import { Dialog } from '../../shared/Dialog'
import { errorMessage, primaryButton, secondaryButton } from '../../shared/ui'

const selectClass =
  'mt-1 block w-full border border-gray-300 bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 ' +
  'focus:ring-brand-navy/20 focus:outline-none disabled:cursor-not-allowed disabled:bg-gray-50 disabled:text-gray-500'
const labelClass = 'block text-sm font-medium text-gray-700'

interface AssignTripDialogProps {
  trip: CompanyTrip
  open: boolean
  onClose: () => void
  onAssigned: (trip: CompanyTrip) => void
}

/**
 * Assigns or replaces the vehicle and the driver of a scheduled trip (SCRUM-56). The lists come from the backend and
 * only hold what fits the trip: vehicles at its departure hub, free at that time, with enough energy and seats; drivers
 * free at that time with a licence valid until the trip ends. Choosing one narrows the other to what goes with it (the
 * driver must hold the vehicle's licence category). One can be changed at a time; the backend checks everything again
 * and its answer is shown above the buttons.
 */
export function AssignTripDialog({ trip, open, onClose, onAssigned }: AssignTripDialogProps) {
  return (
    <Dialog open={open} size="lg" title={`Vehicle and driver of ${trip.title}`} onClose={onClose}>
      {/* Mounted only while open, so each opening starts from the trip's current assignment */}
      {open && <AssignTripForm trip={trip} onClose={onClose} onAssigned={onAssigned} />}
    </Dialog>
  )
}

function AssignTripForm({ trip, onClose, onAssigned }: Omit<AssignTripDialogProps, 'open'>) {
  const queryClient = useQueryClient()
  const [vehicleId, setVehicleId] = useState(trip.vehicleId ?? '')
  const [driverId, setDriverId] = useState(trip.driverId ?? '')

  const vehicles = useQuery({
    queryKey: companyTripKeys.assignableVehicles(trip.id, driverId || undefined),
    queryFn: ({ signal }) => listAssignableVehicles(trip.id, driverId || undefined, signal),
  })
  const drivers = useQuery({
    queryKey: companyTripKeys.assignableDrivers(trip.id, vehicleId || undefined),
    queryFn: ({ signal }) => listAssignableDrivers(trip.id, vehicleId || undefined, signal),
  })

  const assign = useMutation({
    mutationFn: (assignment: TripAssignmentInput) => assignCompanyTrip(trip.id, assignment),
    onSuccess: async (saved) => {
      // The trip, its options and the vehicles' states (RESERVED, or AVAILABLE again) all changed
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: companyTripKeys.all }),
        queryClient.invalidateQueries({ queryKey: vehicleKeys.all }),
      ])
      onAssigned(saved)
    },
  })

  const changes: TripAssignmentInput = {
    ...(vehicleId && vehicleId !== trip.vehicleId ? { vehicleId } : {}),
    ...(driverId && driverId !== trip.driverId ? { driverId } : {}),
  }
  const changed = Object.keys(changes).length > 0

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (changed) assign.mutate(changes)
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <p className="text-sm text-gray-600">
        Only what fits this trip is listed: vehicles at {trip.hubName} with {trip.capacity} seats or more, enough
        energy, and free at that time; drivers free at that time, with a licence valid until the trip ends and the
        category the vehicle requires.
      </p>

      <div>
        <label htmlFor="assign-vehicle" className={labelClass}>
          Vehicle
        </label>
        <select
          id="assign-vehicle"
          className={selectClass}
          value={vehicleId}
          onChange={(event) => setVehicleId(event.target.value)}
          disabled={!vehicles.data}
        >
          <option value="">{vehicles.isPending ? 'Loading…' : trip.vehicleId ? 'Keep the vehicle' : 'No vehicle yet'}</option>
          {vehicles.data?.map((vehicle) => (
            <option key={vehicle.id} value={vehicle.id}>
              {vehicleLabel(vehicle)}
            </option>
          ))}
          {vehicleId && vehicles.data && !vehicles.data.some((vehicle) => vehicle.id === vehicleId) && (
            <option value={vehicleId}>
              {vehicleId === trip.vehicleId ? `${trip.vehicleCode ?? 'Current vehicle'} (current)` : 'Chosen vehicle'}
              {' – no longer fits the trip or the driver'}
            </option>
          )}
        </select>
        <OptionsNote
          query={vehicles}
          empty={`No vehicle at ${trip.hubName} fits this trip${driverId ? ' with this driver' : ''}.`}
        />
      </div>

      <div>
        <label htmlFor="assign-driver" className={labelClass}>
          Driver
        </label>
        <select
          id="assign-driver"
          className={selectClass}
          value={driverId}
          onChange={(event) => setDriverId(event.target.value)}
          disabled={!drivers.data}
        >
          <option value="">{drivers.isPending ? 'Loading…' : trip.driverId ? 'Keep the driver' : 'No driver yet'}</option>
          {drivers.data?.map((driver) => (
            <option key={driver.id} value={driver.id}>
              {driverLabel(driver)}
            </option>
          ))}
          {driverId && drivers.data && !drivers.data.some((driver) => driver.id === driverId) && (
            <option value={driverId}>
              {driverId === trip.driverId ? `${trip.driverName ?? 'Current driver'} (current)` : 'Chosen driver'}
              {' – no longer fits the trip or the vehicle'}
            </option>
          )}
        </select>
        <OptionsNote query={drivers} empty={`No driver fits this trip${vehicleId ? ' with this vehicle' : ''}.`} />
      </div>

      <p className="text-sm text-gray-500">
        The vehicle becomes reserved. A vehicle you replace becomes available again, unless it has other scheduled
        trips. Tourists see the trip once it has both a vehicle and a driver.
      </p>

      {assign.isError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(assign.error, 'Could not save the assignment. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onClose} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={!changed || assign.isPending} className={primaryButton}>
          {assign.isPending ? 'Saving…' : 'Save'}
        </button>
      </div>
    </form>
  )
}

/** Why a list is empty or could not be loaded; nothing while it loads or when it has choices. */
function OptionsNote({ query, empty }: { query: { data?: unknown[]; isError: boolean }; empty: string }) {
  if (query.isError) {
    return <p className="mt-1 text-sm text-red-700">Could not load the choices. Close this window and try again.</p>
  }
  if (query.data && query.data.length === 0) {
    return <p className="mt-1 text-sm text-gray-500">{empty}</p>
  }
  return null
}

/** "BUS-01 · 20 seats · Licence D · 80% energy". */
function vehicleLabel(vehicle: Vehicle): string {
  const parts = [vehicle.code]
  if (vehicle.seatCapacity !== null) parts.push(`${vehicle.seatCapacity} seats`)
  if (vehicle.licenceCategory) parts.push(licenceText(vehicle.licenceCategory))
  if (vehicle.energyLevel !== null) parts.push(`${Math.round(vehicle.energyLevel)}% energy`)
  return parts.join(' · ')
}

/** "Ana Sample · Licences B, D". */
function driverLabel(driver: Driver): string {
  return `${driver.firstName} ${driver.lastName} · ${licencesText(driver.licenceCategories)}`
}
