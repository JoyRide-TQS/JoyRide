import { useQuery } from '@tanstack/react-query'
import { getRouteApi, Link } from '@tanstack/react-router'
import { TicketTable } from '../../components/operator/maintenance/TicketTable'
import { EmptyState, LoadError, LoadingBlocks, PageHeader } from '../../components/operator/PageParts'
import { primaryButton } from '../../components/operator/ui'
import { listMaintenanceTickets, maintenanceTicketKeys } from '../../services/maintenanceTickets'
import type { MaintenanceTicketState } from '../../types/operator'
import { TICKET_STATE_LABELS, TICKET_STATES } from '../../utils/maintenance'

const route = getRouteApi('/operator/maintenance')

/**
 * The maintenance tickets of the operator's company (SCRUM-66), the earliest SLA deadline first, with the overdue ones
 * marked. By default the open ones (open, assigned and in progress); a state in the URL (?state=CLOSED) shows only
 * that state. Tickets are opened from the vehicles page.
 */
export function MaintenancePage() {
  const { state } = route.useSearch()
  const navigate = route.useNavigate()

  const tickets = useQuery({
    queryKey: maintenanceTicketKeys.list(state),
    queryFn: ({ signal }) => listMaintenanceTickets(state, signal),
  })
  const overdue = tickets.data?.filter((ticket) => ticket.overdue).length ?? 0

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
            <TicketTable tickets={tickets.data} busy={tickets.isFetching} />
          </>
        )}
      </section>
    </div>
  )
}
