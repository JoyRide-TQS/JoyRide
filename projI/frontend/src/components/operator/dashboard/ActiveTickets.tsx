import { Link } from '@tanstack/react-router'
import type { DashboardTicket } from '../../../types/operator'
import { formatDeadline, PRIORITY_BADGES, PRIORITY_LABELS, TICKET_STATE_LABELS } from '../../../utils/maintenance'
import { DashboardSection, DashboardTable, NothingToShow } from './DashboardSection'

/**
 * AC10, AC11: the open, assigned and in-progress tickets, the earliest SLA deadline first; the overdue ones are
 * highlighted. There are no technician records, so a ticket is "Assigned" from ASSIGNED on.
 */
export function ActiveTickets({ tickets }: { tickets: DashboardTicket[] }) {
  return (
    <DashboardSection
      title="Maintenance tickets"
      count={tickets.length}
      action={
        <Link to="/operator/maintenance" className="text-sm font-medium text-brand-navy underline">
          Manage tickets
        </Link>
      }
    >
      {tickets.length === 0 ? (
        <NothingToShow text="No active maintenance tickets to display." />
      ) : (
        <DashboardTable
          label="Maintenance tickets"
          head={['Ticket', 'Vehicle', 'Priority', 'State', 'Technician', 'SLA deadline']}
        >
          {tickets.map((ticket) => (
            <tr key={ticket.id} className={ticket.overdue ? 'bg-red-50' : undefined}>
              <td className="px-5 py-3 font-semibold text-brand-navy">{ticket.title}</td>
              <td className="px-5 py-3 font-medium text-gray-700">{ticket.vehicleCode}</td>
              <td className="px-5 py-3">
                <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${PRIORITY_BADGES[ticket.priority]}`}>
                  {PRIORITY_LABELS[ticket.priority]}
                </span>
              </td>
              <td className="px-5 py-3 text-gray-700">{TICKET_STATE_LABELS[ticket.state]}</td>
              <td className="px-5 py-3 text-gray-700">{ticket.assigned ? 'Assigned' : 'Unassigned'}</td>
              <td className="px-5 py-3 whitespace-nowrap">
                <span className={ticket.overdue ? 'font-semibold text-red-800' : 'text-gray-700'}>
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
        </DashboardTable>
      )}
    </DashboardSection>
  )
}
