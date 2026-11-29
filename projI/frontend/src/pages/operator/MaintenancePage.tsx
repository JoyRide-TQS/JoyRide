import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { CancelTicketDialog } from '../../components/operator/maintenance/CancelTicketDialog'
import { CloseTicketDialog } from '../../components/operator/maintenance/CloseTicketDialog'
import { TicketTable } from '../../components/operator/maintenance/TicketTable'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/shared/PageParts'
import { primaryButton } from '../../components/shared/ui'
import {
  changeMaintenanceTicketState,
  listMaintenanceTickets,
  maintenanceTicketKeys,
} from '../../services/maintenanceTickets'
import { vehicleKeys } from '../../services/vehicles'
import type { MaintenanceOutcome, MaintenanceTicket, MaintenanceTicketState } from '../../types/operator'
import { TICKET_STATE_LABELS, TICKET_STATES } from '../../utils/maintenance'
import { STATE_LABELS } from '../../utils/vehicleStates'
import { apiErrorMessage } from '../../services/ApiError'

const route = getRouteApi('/operator/maintenance')

/**
 * The maintenance tickets of the operator's company (SCRUM-66), the earliest SLA deadline first, with the overdue ones
 * marked. By default the open ones (open, assigned and in progress); a state in the URL (?state=CLOSED) shows only
 * that state. Tickets are opened from the vehicles page. Here the operator follows them through their lifecycle
 * (SCRUM-67): ticks "Assigned" when a technician takes one, starts the repair, closes it as repaired or not repairable,
 * or cancels a duplicate; closing or cancelling a vehicle's last open ticket takes it out of maintenance.
 */
export function MaintenancePage() {
  const { state } = route.useSearch()
  const navigate = route.useNavigate()

  const tickets = useQuery({
    queryKey: maintenanceTicketKeys.list(state),
    queryFn: ({ signal }) => listMaintenanceTickets(state, signal),
  })
  const overdue = tickets.data?.filter((ticket) => ticket.overdue).length ?? 0
  const queryClient = useQueryClient()
  const [message, setMessage] = useState<{ tone: 'error' | 'success'; text: string } | null>(null)
  const [closing, setClosing] = useState<MaintenanceTicket | null>(null)
  const [cancelling, setCancelling] = useState<MaintenanceTicket | null>(null)

  const change = useMutation({
    mutationFn: ({ ticket, state, outcome }: TicketChange) => changeMaintenanceTicketState(ticket.id, state, outcome),
    onSuccess: (updated) => setMessage({ tone: 'success', text: changedText(updated) }),
    onError: (error, { ticket }) => {
      setMessage({
        tone: 'error',
        text: `"${ticket.title}": ${apiErrorMessage(error, 'Could not change the ticket. Check your connection.')}`,
      })
    },
    // The vehicle may have left maintenance; another operator may have changed the ticket in the meantime
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: maintenanceTicketKeys.all }),
        queryClient.invalidateQueries({ queryKey: vehicleKeys.all }),
      ]),
  })

  function changeTicket(ticket: MaintenanceTicket, state: MaintenanceTicketState, outcome?: MaintenanceOutcome) {
    setMessage(null)
    change.mutate({ ticket, state, outcome })
  }

  function select(next: MaintenanceTicketState | undefined) {
    void navigate({ search: next ? { state: next } : {} })
  }

  const choices: { state?: MaintenanceTicketState; label: string }[] = [
    { label: 'All open' },
    ...TICKET_STATES.map((value) => ({ state: value, label: TICKET_STATE_LABELS[value] })),
  ]

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Maintenance" />
      <p className="mt-3 max-w-2xl text-gray-600">
        Your company's maintenance tickets and their deadlines. To open one, use "Open ticket" on a vehicle in{' '}
        <Link to="/operator/vehicles" className="font-medium text-brand-navy underline">
          Vehicles
        </Link>
        .
      </p>

      {message && (
        <Notice tone={message.tone} onDismiss={() => setMessage(null)}>
          {message.text}
        </Notice>
      )}

      <div role="group" aria-label="Filter by state" className="mt-8 flex flex-wrap gap-2">
        {choices.map((choice) => {
          const active = choice.state === state
          return (
            <button
              key={choice.label}
              type="button"
              aria-pressed={active}
              onClick={() => select(choice.state)}
              className={`clip-corners border px-3 py-1.5 text-sm font-medium ${
                active
                  ? 'border-brand-navy bg-brand-navy text-white'
                  : 'border-gray-300 bg-white text-brand-navy hover:bg-gray-50'
              }`}
            >
              {choice.label}
            </button>
          )
        })}
      </div>

      <section aria-label="Maintenance tickets" aria-busy={tickets.isFetching}>
        {tickets.isPending && <LoadingBlocks label="Loading tickets" />}
        {tickets.isError && (
          <LoadError title="Could not load the tickets" error={tickets.error} onRetry={() => void tickets.refetch()} />
        )}
        {tickets.data && tickets.data.length === 0 && (
          <EmptyState
            title={state ? `No ${TICKET_STATE_LABELS[state].toLowerCase()} tickets` : 'No open tickets'}
            text={state ? undefined : 'Every vehicle is out of maintenance, or its tickets are closed.'}
          >
            <Link to="/operator/vehicles" className={primaryButton}>
              Go to vehicles
            </Link>
          </EmptyState>
        )}
        {tickets.data && tickets.data.length > 0 && (
          <>
            {overdue > 0 && (
              <p className="mt-6 border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
                {overdue === 1 ? '1 ticket is' : `${overdue} tickets are`} past its SLA deadline.
              </p>
            )}
            <TicketTable
              tickets={tickets.data}
              busy={tickets.isFetching}
              pendingId={change.isPending ? change.variables.ticket.id : undefined}
              onAssign={(ticket, assigned) => changeTicket(ticket, assigned ? 'ASSIGNED' : 'OPEN')}
              onStart={(ticket) => changeTicket(ticket, 'IN_PROGRESS')}
              onClose={(ticket) => {
                setMessage(null)
                setClosing(ticket)
              }}
              onCancel={(ticket) => {
                setMessage(null)
                setCancelling(ticket)
              }}
            />
          </>
        )}
      </section>

      <CloseTicketDialog
        ticket={closing}
        onCancel={() => setClosing(null)}
        onConfirm={(ticket, outcome) => {
          setClosing(null)
          changeTicket(ticket, 'CLOSED', outcome)
        }}
      />
      <CancelTicketDialog
        ticket={cancelling}
        onKeep={() => setCancelling(null)}
        onConfirm={(ticket) => {
          setCancelling(null)
          changeTicket(ticket, 'CANCELLED')
        }}
      />
    </div>
  )
}

interface TicketChange {
  ticket: MaintenanceTicket
  state: MaintenanceTicketState
  outcome?: MaintenanceOutcome
}

/** What the change did to the ticket and, when it was closed or cancelled, to its vehicle. */
function changedText(ticket: MaintenanceTicket): string {
  const name = `"${ticket.title}" (${ticket.vehicleCode})`
  switch (ticket.state) {
    case 'ASSIGNED':
      return `${name} is assigned to a technician.`
    case 'OPEN':
      return `${name} is no longer assigned.`
    case 'IN_PROGRESS':
      return `The repair of ${name} started.`
    case 'CLOSED': {
      const sla = ticket.slaMet ? 'within its SLA' : 'after its SLA deadline'
      return `${name} was closed ${sla}. ${vehicleText(ticket)}`
    }
    case 'CANCELLED':
      return `${name} was cancelled. ${vehicleText(ticket)}`
  }
}

function vehicleText(ticket: MaintenanceTicket): string {
  if (ticket.vehicleState === 'UNDER_MAINTENANCE') {
    return `${ticket.vehicleCode} stays in maintenance: it has another open ticket.`
  }
  return `${ticket.vehicleCode} is now ${STATE_LABELS[ticket.vehicleState].toLowerCase()}.`
}
