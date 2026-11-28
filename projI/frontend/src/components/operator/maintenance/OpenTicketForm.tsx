import { useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../../../services/ApiError'
import { companyTripKeys } from '../../../services/companyTrips'
import { maintenanceTicketKeys, openMaintenanceTicket } from '../../../services/maintenanceTickets'
import { vehicleKeys } from '../../../services/vehicles'
import type { MaintenancePriority, MaintenanceTicket, Vehicle } from '../../../types/operator'
import { PRIORITIES } from '../../../utils/maintenance'
import { errorMessage, primaryButton, secondaryButton } from '../../shared/ui'

const TITLE_MAX = 255
const DESCRIPTION_MAX = 2000

const inputClass =
  'mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 ' +
  'focus:outline-none'
const labelClass = 'block text-sm font-medium text-gray-700'

interface OpenTicketFormProps {
  vehicle: Vehicle
  /** What the description starts with, e.g. what a tourist reported (SCRUM-65) */
  initialDescription?: string
  onCancel: () => void
  onOpened: (ticket: MaintenanceTicket) => void
}

/**
 * Opens a maintenance ticket for a damaged vehicle (SCRUM-66): a title, an optional description and a priority, which
 * sets the SLA deadline (BR29). The vehicle goes into maintenance and, if it was reserved, leaves its scheduled trips.
 * The API checks everything: a field it refuses is shown next to it (400), any other reason above the buttons (422).
 */
export function OpenTicketForm({ vehicle, initialDescription = '', onCancel, onOpened }: OpenTicketFormProps) {
  const queryClient = useQueryClient()
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState(initialDescription)
  const [priority, setPriority] = useState<MaintenancePriority | null>(null)
  const [noPriority, setNoPriority] = useState(false)

  const open = useMutation({
    mutationFn: openMaintenanceTicket,
    onSuccess: async (ticket) => {
      const invalidations = [
        queryClient.invalidateQueries({ queryKey: vehicleKeys.all }),
        queryClient.invalidateQueries({ queryKey: maintenanceTicketKeys.all }),
      ]
      // A reserved vehicle leaves its scheduled trips (as in SCRUM-56)
      if (vehicle.state === 'RESERVED') {
        invalidations.push(queryClient.invalidateQueries({ queryKey: companyTripKeys.all }))
      }
      await Promise.all(invalidations)
      onOpened(ticket)
    },
  })

  const fieldErrors = open.error instanceof ApiError ? open.error.fieldErrors : {}
  const formError = open.isError && Object.keys(fieldErrors).length === 0 ? open.error : null
  const priorityError = noPriority ? 'Choose a priority.' : fieldErrors.priority

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!priority) {
      setNoPriority(true)
      return
    }
    const trimmed = description.trim()
    open.mutate({ vehicleId: vehicle.id, title: title.trim(), description: trimmed || null, priority })
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      <p className="text-sm text-gray-600">
        {vehicle.code} goes into maintenance and can't be used for trips until its tickets are closed.
        {vehicle.state === 'RESERVED' && ' It leaves its scheduled trips: assign them another vehicle afterwards.'}
      </p>

      <div>
        <label htmlFor="ticket-title" className={labelClass}>
          Title
        </label>
        <input
          id="ticket-title"
          name="title"
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          required
          maxLength={TITLE_MAX}
          autoComplete="off"
          placeholder="Flat tyre"
          aria-invalid={fieldErrors.title ? true : undefined}
          aria-describedby={fieldErrors.title ? 'ticket-title-error' : undefined}
          className={`${inputClass} ${fieldErrors.title ? 'border-red-400' : 'border-gray-300'}`}
        />
        <FieldError id="ticket-title-error" message={fieldErrors.title} />
      </div>

      <div>
        <label htmlFor="ticket-description" className={labelClass}>
          Description <span className="font-normal text-gray-500">(optional)</span>
        </label>
        <textarea
          id="ticket-description"
          name="description"
          value={description}
          onChange={(event) => setDescription(event.target.value)}
          rows={4}
          maxLength={DESCRIPTION_MAX}
          placeholder="What is wrong with the vehicle?"
          aria-invalid={fieldErrors.description ? true : undefined}
          aria-describedby={fieldErrors.description ? 'ticket-description-error' : 'ticket-description-count'}
          className={`${inputClass} ${fieldErrors.description ? 'border-red-400' : 'border-gray-300'}`}
        />
        <p id="ticket-description-count" className="mt-1 text-right text-xs text-gray-500">
          {description.length}/{DESCRIPTION_MAX}
        </p>
        <FieldError id="ticket-description-error" message={fieldErrors.description} />
      </div>

      <fieldset
        aria-invalid={priorityError ? true : undefined}
        aria-describedby={priorityError ? 'ticket-priority-error' : undefined}
      >
        <legend className={labelClass}>Priority</legend>
        <div className="mt-2 grid gap-2 sm:grid-cols-3">
          {PRIORITIES.map((option) => (
            <label
              key={option.value}
              className="flex cursor-pointer items-start gap-2 border border-gray-200 px-3 py-2 text-sm hover:bg-gray-50 has-checked:border-brand-navy has-checked:bg-brand-navy/5"
            >
              <input
                type="radio"
                name="priority"
                value={option.value}
                checked={priority === option.value}
                onChange={() => {
                  setNoPriority(false)
                  setPriority(option.value)
                }}
                className="mt-0.5 h-4 w-4 accent-brand-navy"
              />
              <span>
                <span className="block font-medium text-brand-navy">{option.label}</span>
                <span className="block text-xs text-gray-500">Fixed {option.sla}</span>
              </span>
            </label>
          ))}
        </div>
        <FieldError id="ticket-priority-error" message={priorityError} />
      </fieldset>

      {formError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {errorMessage(formError, 'Could not open the ticket. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button type="button" onClick={onCancel} className={secondaryButton}>
          Cancel
        </button>
        <button type="submit" disabled={open.isPending} className={primaryButton}>
          {open.isPending ? 'Opening…' : 'Open ticket'}
        </button>
      </div>
    </form>
  )
}

function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null
  return (
    <p id={id} className="mt-1 text-sm text-red-700">
      {message}
    </p>
  )
}
