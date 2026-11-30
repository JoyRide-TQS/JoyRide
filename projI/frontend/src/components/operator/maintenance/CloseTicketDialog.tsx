import { useState, type FormEvent } from 'react'
import type { MaintenanceOutcome, MaintenanceTicket } from '../../../types/operator'
import { Dialog } from '../../shared/Dialog'
import { primaryButton, secondaryButton } from '../../shared/ui'

interface CloseTicketDialogProps {
  /** The ticket to close; the dialog is closed without one */
  ticket: MaintenanceTicket | null
  onCancel: () => void
  onConfirm: (ticket: MaintenanceTicket, outcome: MaintenanceOutcome) => void
}

const OUTCOMES: { value: MaintenanceOutcome; label: string; text: string }[] = [
  {
    value: 'REPAIRED',
    label: 'Repaired',
    text: 'The vehicle becomes available again, unless it has another open ticket.',
  },
  {
    value: 'NOT_REPAIRABLE',
    label: 'Not repairable',
    text: "The vehicle is retired for good and its other open tickets are closed too. This can't be undone.",
  },
]

/** Closing a ticket (SCRUM-67): the operator says whether the vehicle was repaired; the time is recorded as now. */
export function CloseTicketDialog({ ticket, onCancel, onConfirm }: CloseTicketDialogProps) {
  return (
    <Dialog open={ticket !== null} title={`Close "${ticket?.title ?? ''}"?`} onClose={onCancel}>
      {ticket && <CloseTicketForm key={ticket.id} ticket={ticket} onCancel={onCancel} onConfirm={onConfirm} />}
    </Dialog>
  )
}

function CloseTicketForm({ ticket, onCancel, onConfirm }: CloseTicketDialogProps & { ticket: MaintenanceTicket }) {
  const [outcome, setOutcome] = useState<MaintenanceOutcome>('REPAIRED')

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    onConfirm(ticket, outcome)
  }

  return (
    <form onSubmit={handleSubmit}>
      <fieldset>
        <legend className="text-gray-600">Was {ticket.vehicleCode} repaired?</legend>
        <div className="mt-3 space-y-2">
          {OUTCOMES.map((option) => (
            <label
              key={option.value}
              className="flex cursor-pointer items-start gap-3 border border-gray-200 px-3 py-2 text-sm hover:bg-gray-50 has-checked:border-brand-navy has-checked:bg-brand-navy/5"
            >
              <input
                type="radio"
                name="outcome"
                value={option.value}
                checked={outcome === option.value}
                onChange={() => setOutcome(option.value)}
                className="mt-0.5 h-4 w-4 accent-brand-navy"
              />
              <span>
                <span className="block font-medium text-brand-navy">{option.label}</span>
                <span className="block text-xs text-gray-500">{option.text}</span>
              </span>
            </label>
          ))}
        </div>
      </fieldset>
      <div className="mt-6 flex justify-end gap-3">
        <button type="button" className={secondaryButton} onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className={primaryButton}>
          {outcome === 'NOT_REPAIRABLE' ? 'Close and retire vehicle' : 'Close ticket'}
        </button>
      </div>
    </form>
  )
}
