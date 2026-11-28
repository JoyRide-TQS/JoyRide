import type { MaintenanceTicket } from '../../../types/operator'
import { Dialog } from '../../shared/Dialog'
import { primaryButton, secondaryButton } from '../../shared/ui'

interface CancelTicketDialogProps {
  /** The ticket to cancel; the dialog is closed without one */
  ticket: MaintenanceTicket | null
  onKeep: () => void
  onConfirm: (ticket: MaintenanceTicket) => void
}

/** Cancelling a duplicate or invalid report (SCRUM-67) can't be undone, so the operator confirms it first. */
export function CancelTicketDialog({ ticket, onKeep, onConfirm }: CancelTicketDialogProps) {
  return (
    <Dialog open={ticket !== null} title={`Cancel "${ticket?.title ?? ''}"?`} onClose={onKeep}>
      <p className="text-gray-600">
        Cancel a ticket that is a duplicate or was reported by mistake. {ticket?.vehicleCode} becomes available again,
        unless it has another open ticket.
      </p>
      <div className="mt-6 flex justify-end gap-3">
        <button type="button" className={secondaryButton} onClick={onKeep}>
          Keep ticket
        </button>
        <button type="button" className={primaryButton} onClick={() => ticket && onConfirm(ticket)}>
          Cancel ticket
        </button>
      </div>
    </Dialog>
  )
}
