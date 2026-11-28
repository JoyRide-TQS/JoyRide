import type { MaintenanceTicket } from '../../../types/operator'
import { ConfirmDialog } from '../../shared/ConfirmDialog'

interface CancelTicketDialogProps {
  /** The ticket to cancel; the dialog is closed without one */
  ticket: MaintenanceTicket | null
  onKeep: () => void
  onConfirm: (ticket: MaintenanceTicket) => void
}

/** Cancelling a duplicate or invalid report (SCRUM-67) can't be undone, so the operator confirms it first. */
export function CancelTicketDialog({ ticket, onKeep, onConfirm }: CancelTicketDialogProps) {
  return (
    <ConfirmDialog
      open={ticket !== null}
      title={`Cancel "${ticket?.title ?? ''}"?`}
      confirmLabel="Cancel ticket"
      cancelLabel="Keep ticket"
      onCancel={onKeep}
      onConfirm={() => ticket && onConfirm(ticket)}
    >
      <p className="text-gray-600">
        Cancel a ticket that is a duplicate or was reported by mistake. {ticket?.vehicleCode} becomes available again,
        unless it has another open ticket.
      </p>
    </ConfirmDialog>
  )
}
