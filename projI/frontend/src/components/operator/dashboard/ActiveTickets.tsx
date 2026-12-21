import { Link } from '@tanstack/react-router'
import type { DashboardTicket } from '../../../types/operator'
import { formatDeadline, PRIORITY_BADGES, PRIORITY_LABELS, TICKET_STATE_LABELS } from '../../../utils/maintenance'
import { formatSpan } from '../../../utils/relativeTime'
import { ClockIcon, VehicleIcon } from '../../shared/icons'
import { DashboardSection, DashboardTable, NothingToShow } from './DashboardSection'
import { AlertIcon, PersonIcon } from './icons'

/**
 * AC10, AC11: the open, assigned and in-progress tickets, the earliest SLA deadline first. The deadline shows the time
 * left ("20 h"), or a red warning sign and how late it is when overdue; the exact time is on hover. There are no
 * technician records, so a ticket is "Assigned" from ASSIGNED on.
 */
export function ActiveTickets({ tickets, now }: { tickets: DashboardTicket[]; now: Date }) {
  return (
    <DashboardSection
      id="maintenance-tickets"
      title="Maintenance"
      count={tickets.length}
      action={
        <Link to="/operator/maintenance" className="text-sm font-medium text-brand-navy underline">
          Manage
        </Link>
      }
    >
      {tickets.length === 0 ? (
        <NothingToShow title="No open tickets" />
      ) : (
        <DashboardTable
          label="Maintenance tickets"
          head={[
            { text: 'Deadline', icon: <ClockIcon /> },
            { text: 'Problem' },
            { text: 'Vehicle', icon: <VehicleIcon className="h-4 w-4" /> },
            { text: 'Priority' },
            { text: 'Status' },
            { text: 'Technician', icon: <PersonIcon /> },
          ]}
        >
          {tickets.map((ticket) => (
            <tr key={ticket.id} className={ticket.overdue ? 'bg-red-50' : undefined}>
              <td className="px-5 py-3 whitespace-nowrap" title={formatDeadline(ticket.slaDeadline)}>
                <Deadline ticket={ticket} now={now} />
              </td>
              <td className="px-5 py-3 font-semibold text-brand-navy">{ticket.title}</td>
              <td className="px-5 py-3 font-medium text-gray-700">{ticket.vehicleCode}</td>
              <td className="px-5 py-3">
                <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${PRIORITY_BADGES[ticket.priority]}`}>
                  {PRIORITY_LABELS[ticket.priority]}
                </span>
              </td>
              <td className="px-5 py-3 text-gray-700">{TICKET_STATE_LABELS[ticket.state]}</td>
              <td className="px-5 py-3">
                <span
                  className={`inline-flex items-center gap-1.5 ${ticket.assigned ? 'text-gray-700' : 'font-semibold text-brand-orange-dark'}`}
                >
                  <PersonIcon />
                  {ticket.assigned ? 'Assigned' : 'Unassigned'}
                </span>
              </td>
            </tr>
          ))}
        </DashboardTable>
      )}
    </DashboardSection>
  )
}

/** "⚠ +2 h" in red when overdue (AC11), "◷ 20 h" left otherwise; screen readers hear it in words. */
function Deadline({ ticket, now }: { ticket: DashboardTicket; now: Date }) {
  const diff = new Date(ticket.slaDeadline).getTime() - now.getTime()
  if (ticket.overdue) {
    const late = formatSpan(-diff)
    return (
      <span className="inline-flex items-center gap-1.5 bg-red-100 px-2.5 py-1 text-xs font-semibold text-red-800">
        <AlertIcon />
        <span aria-hidden="true">+{late}</span>
        <span className="sr-only">Overdue by {late}</span>
      </span>
    )
  }
  const left = diff > 0 ? formatSpan(diff) : '0 min'
  return (
    <span className="inline-flex items-center gap-1.5 font-semibold text-brand-navy">
      <ClockIcon />
      <span aria-hidden="true">{left}</span>
      <span className="sr-only">Due in {left}</span>
    </span>
  )
}
