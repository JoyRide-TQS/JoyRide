import type { MaintenanceTicket } from '../../../types/operator'
import {
  formatDeadline,
  isOpenTicket,
  OUTCOME_LABELS,
  PRIORITY_BADGES,
  PRIORITY_LABELS,
  TICKET_STATE_LABELS,
} from '../../../utils/maintenance'
import { secondaryButton } from '../../shared/ui'

interface TicketTableProps {
  tickets: MaintenanceTicket[]
  /** The list is being reloaded */
  busy: boolean
  /** The ticket whose change is on its way, if any */
  pendingId?: string
  /** The "Assigned" box was ticked (true) or unticked (false) */
  onAssign: (ticket: MaintenanceTicket, assigned: boolean) => void
  onStart: (ticket: MaintenanceTicket) => void
  onClose: (ticket: MaintenanceTicket) => void
  onCancel: (ticket: MaintenanceTicket) => void
}

/**
 * The company's tickets as a table, in the backend's order (the earliest SLA deadline first), with what the operator
 * can do with each one, following the ticket lifecycle (SCRUM-67): tick "Assigned" when a technician takes it, start the
 * repair, then close it; an open or assigned ticket can be cancelled. The backend checks every change again.
 */
export function TicketTable({ tickets, busy, pendingId, onAssign, onStart, onClose, onCancel }: TicketTableProps) {
  return (
    <div className="mt-6 overflow-x-auto border border-gray-200 bg-white">
      <table className="w-full min-w-[72rem] text-left text-sm" aria-busy={busy}>
        <thead className="border-b border-gray-200 bg-gray-50 text-xs font-semibold tracking-wide text-brand-navy uppercase">
          <tr>
            <th scope="col" className="px-5 py-3">Ticket</th>
            <th scope="col" className="px-5 py-3">Vehicle</th>
            <th scope="col" className="px-5 py-3">Priority</th>
            <th scope="col" className="px-5 py-3">State</th>
            <th scope="col" className="px-5 py-3">Opened</th>
            <th scope="col" className="px-5 py-3">SLA deadline</th>
            <th scope="col" className="px-5 py-3">Assigned</th>
            <th scope="col" className="px-5 py-3 text-right">
              <span className="sr-only">Actions</span>
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {tickets.map((ticket) => {
            const pending = pendingId === ticket.id
            const open = isOpenTicket(ticket.state)
            return (
              <tr key={ticket.id}>
                <td className="px-5 py-4">
                  <span className="block font-semibold text-brand-navy">{ticket.title}</span>
                  {ticket.description && (
                    <span className="block max-w-md truncate text-xs text-gray-500" title={ticket.description}>
                      {ticket.description}
                    </span>
                  )}
                </td>
                <td className="px-5 py-4 font-medium text-gray-700">{ticket.vehicleCode}</td>
                <td className="px-5 py-4">
                  <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${PRIORITY_BADGES[ticket.priority]}`}>
                    {PRIORITY_LABELS[ticket.priority]}
                  </span>
                </td>
                <td className="px-5 py-4 text-gray-600">
                  <span className="block">{TICKET_STATE_LABELS[ticket.state]}</span>
                  {ticket.outcome && (
                    <span className="block text-xs text-gray-500">
                      {OUTCOME_LABELS[ticket.outcome]}
                      {ticket.closedAt && `, ${formatDeadline(ticket.closedAt)}`}
                    </span>
                  )}
                </td>
                <td className="px-5 py-4 text-gray-600">{formatDeadline(ticket.openedAt)}</td>
                <td className="px-5 py-4">
                  <span className={ticket.overdue ? 'font-semibold text-red-800' : 'text-gray-600'}>
                    {formatDeadline(ticket.slaDeadline)}
                  </span>
                  <SlaBadge ticket={ticket} />
                </td>
                <td className="px-5 py-4">
                  {open ? (
                    <input
                      type="checkbox"
                      checked={ticket.state !== 'OPEN'}
                      // Once the repair has started the ticket stays with its technician
                      disabled={pending || ticket.state === 'IN_PROGRESS'}
                      onChange={(event) => onAssign(ticket, event.target.checked)}
                      aria-label={`${ticket.title} (${ticket.vehicleCode}) is assigned to a technician`}
                      className="h-4 w-4 accent-brand-navy disabled:cursor-not-allowed"
                    />
                  ) : (
                    <span className="text-gray-400">—</span>
                  )}
                </td>
                <td className="px-5 py-4">
                  <div className="flex flex-wrap justify-end gap-2">
                    {ticket.state === 'ASSIGNED' && (
                      <ActionButton label="Start repair" ticket={ticket} disabled={pending} onClick={onStart} />
                    )}
                    {ticket.state === 'IN_PROGRESS' && (
                      <ActionButton label="Close ticket" ticket={ticket} disabled={pending} onClick={onClose} />
                    )}
                    {(ticket.state === 'OPEN' || ticket.state === 'ASSIGNED') && (
                      <ActionButton label="Cancel ticket" ticket={ticket} disabled={pending} onClick={onCancel} />
                    )}
                  </div>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

/** Overdue while open; once closed, whether the SLA was met (BR30). */
function SlaBadge({ ticket }: { ticket: MaintenanceTicket }) {
  if (ticket.overdue) return <Badge className="bg-red-100 text-red-800">Overdue</Badge>
  if (ticket.slaMet === true) return <Badge className="bg-emerald-100 text-emerald-800">SLA met</Badge>
  if (ticket.slaMet === false) return <Badge className="bg-red-100 text-red-800">SLA breached</Badge>
  return null
}

function Badge({ className, children }: { className: string; children: string }) {
  return <span className={`ml-2 inline-block px-2.5 py-1 text-xs font-semibold ${className}`}>{children}</span>
}

interface ActionButtonProps {
  label: string
  ticket: MaintenanceTicket
  disabled: boolean
  onClick: (ticket: MaintenanceTicket) => void
}

function ActionButton({ label, ticket, disabled, onClick }: ActionButtonProps) {
  return (
    <button
      type="button"
      disabled={disabled}
      onClick={() => onClick(ticket)}
      aria-label={`${label}: ${ticket.title} (${ticket.vehicleCode})`}
      className={`${secondaryButton} px-3 py-1.5 text-xs`}
    >
      {label}
    </button>
  )
}
