import type { MaintenanceTicket } from '../../../types/operator'
import { formatDeadline, PRIORITY_BADGES, PRIORITY_LABELS, TICKET_STATE_LABELS } from '../../../utils/maintenance'

/** The company's tickets as a table, in the backend's order (the earliest SLA deadline first). */
export function TicketTable({ tickets, busy }: { tickets: MaintenanceTicket[]; busy: boolean }) {
  return (
    <div className="mt-6 overflow-x-auto border border-gray-200 bg-white">
      <table className="w-full min-w-[56rem] text-left text-sm" aria-busy={busy}>
        <thead className="border-b border-gray-200 bg-gray-50 text-xs font-semibold tracking-wide text-brand-navy uppercase">
          <tr>
            <th scope="col" className="px-5 py-3">Ticket</th>
            <th scope="col" className="px-5 py-3">Vehicle</th>
            <th scope="col" className="px-5 py-3">Priority</th>
            <th scope="col" className="px-5 py-3">State</th>
            <th scope="col" className="px-5 py-3">Opened</th>
            <th scope="col" className="px-5 py-3">SLA deadline</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {tickets.map((ticket) => (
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
              <td className="px-5 py-4 text-gray-600">{TICKET_STATE_LABELS[ticket.state]}</td>
              <td className="px-5 py-4 text-gray-600">{formatDeadline(ticket.openedAt)}</td>
              <td className="px-5 py-4">
                <span className={ticket.overdue ? 'font-semibold text-red-800' : 'text-gray-600'}>
                  {formatDeadline(ticket.slaDeadline)}
                </span>
                {ticket.overdue && (
                  <span className="ml-2 inline-block bg-red-100 px-2.5 py-1 text-xs font-semibold text-red-800">
                    Overdue
                  </span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
