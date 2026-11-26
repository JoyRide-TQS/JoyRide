import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { DashboardSection } from '../../components/operator/dashboard/DashboardSection'
import { EmptyState, LoadError, LoadingBlocks, PageHeader } from '../../components/operator/PageParts'
import { RevenueChart } from '../../components/operator/revenue/RevenueChart'
import { RevenueByDay, RevenueByTrip, RevenueByVehicle } from '../../components/operator/revenue/RevenueTables'
import { primaryButton, secondaryButton } from '../../components/operator/ui'
import { useAuth } from '../../hooks/useAuth'
import { getRevenue, revenueKeys } from '../../services/revenue'
import type { Revenue } from '../../types/operator'
import { dayLabel } from '../../utils/revenueDays'
import { formatPrice } from '../../utils/tripFormat'

const route = getRouteApi('/operator/revenue')

const START_AFTER_END = 'The start date must not be after the end date.'

/**
 * The revenue dashboard (SCRUM-72): the company's part of the payments confirmed in a period minus the refunds made
 * in it, each on its day in Lisbon time: in total, by day (a chart and its numbers), by trip and by vehicle. The period
 * is in the URL (?from=&to=); without it, the last 30 days (AC4).
 */
export function RevenuePage() {
  const { from, to } = route.useSearch()
  const { user } = useAuth()
  const companyId = user?.companyId ?? null

  const revenue = useQuery({
    queryKey: revenueKeys.forPeriod(companyId ?? 'none', from, to),
    queryFn: ({ signal }) => getRevenue(companyId as string, from, to, signal),
    enabled: companyId !== null,
  })

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Revenue" title="What the company earned">
        <PeriodForm key={`${from ?? ''}/${to ?? ''}`} from={from} to={to} shown={revenue.data} />
      </PageHeader>

      {companyId === null ? (
        <EmptyState
          title="Your account has no company yet"
          text="An admin has to add you to a company before you can see its revenue."
        />
      ) : (
        <div aria-busy={revenue.isFetching}>
          {revenue.isPending && <LoadingBlocks label="Loading the revenue" count={3} />}
          {revenue.isError && (
            <LoadError
              title="Could not load the revenue"
              error={revenue.error}
              onRetry={() => void revenue.refetch()}
            />
          )}
          {revenue.data && <RevenueReport revenue={revenue.data} />}
        </div>
      )}
    </div>
  )
}

/** AC4: the first and last day (both included); the start may not be after the end. */
function PeriodForm({ from, to, shown }: { from?: string; to?: string; shown?: Revenue }) {
  const navigate = route.useNavigate()
  const [start, setStart] = useState(from ?? shown?.from ?? '')
  const [end, setEnd] = useState(to ?? shown?.to ?? '')
  const [error, setError] = useState<string | null>(null)
  // Until the operator types, the fields show the period the API answered (the last 30 days by default)
  const startShown = start || shown?.from || ''
  const endShown = end || shown?.to || ''

  function submit(event: FormEvent) {
    event.preventDefault()
    if (startShown && endShown && startShown > endShown) {
      setError(START_AFTER_END)
      return
    }
    setError(null)
    void navigate({ search: { from: startShown || undefined, to: endShown || undefined } })
  }

  return (
    <form onSubmit={submit} noValidate className="flex flex-wrap items-end gap-3">
      <label className="flex flex-col text-sm font-medium text-brand-navy">
        From
        <input
          type="date"
          value={startShown}
          onChange={(event) => setStart(event.target.value)}
          aria-invalid={error !== null}
          aria-describedby={error ? 'period-error' : undefined}
          className="mt-1 border border-gray-300 bg-white px-3 py-2 font-normal"
        />
      </label>
      <label className="flex flex-col text-sm font-medium text-brand-navy">
        To
        <input
          type="date"
          value={endShown}
          onChange={(event) => setEnd(event.target.value)}
          aria-invalid={error !== null}
          aria-describedby={error ? 'period-error' : undefined}
          className="mt-1 border border-gray-300 bg-white px-3 py-2 font-normal"
        />
      </label>
      <button type="submit" className={primaryButton}>
        Show
      </button>
      {(from || to) && (
        <button type="button" onClick={() => void navigate({ search: {} })} className={secondaryButton}>
          Last 30 days
        </button>
      )}
      {error && (
        <p id="period-error" role="alert" className="w-full text-sm font-medium text-red-700">
          {error}
        </p>
      )}
    </form>
  )
}

function RevenueReport({ revenue }: { revenue: Revenue }) {
  const received = revenue.days.reduce((sum, day) => sum + day.received, 0)
  const refunded = revenue.days.reduce((sum, day) => sum + day.refunded, 0)
  const period = `${dayLabel(revenue.from)} – ${dayLabel(revenue.to)}`

  return (
    <>
      <section aria-label="Total" className="mt-8 grid gap-4 sm:grid-cols-3">
        <Figure label={`Revenue, ${period}`} value={revenue.total} strong />
        <Figure label="Received" value={received} />
        <Figure label="Refunded" value={-refunded} />
      </section>

      {revenue.days.length === 0 ? (
        <EmptyState
          title="No revenue for this period"
          text="No payment was confirmed and nothing was refunded on these days. Choose another period above."
        />
      ) : (
        <>
          <DashboardSection id="revenue-days" title="By day" count={revenue.days.length}>
            <RevenueChart from={revenue.from} to={revenue.to} days={revenue.days} />
            <details className="mt-2">
              <summary className="cursor-pointer text-sm font-medium text-brand-navy">Show the numbers by day</summary>
              <RevenueByDay days={revenue.days} />
            </details>
          </DashboardSection>
          <RevenueByTrip trips={revenue.trips} />
          <RevenueByVehicle vehicles={revenue.vehicles} />
        </>
      )}
      <p className="mt-10 text-xs text-gray-500">
        Days in Lisbon time. Only payments confirmed online count, each company getting its own trips&apos; part of an
        itinerary; a refund comes off the day it was made.
      </p>
    </>
  )
}

function Figure({ label, value, strong = false }: { label: string; value: number; strong?: boolean }) {
  let tone = value < 0 ? 'text-red-700' : 'text-brand-navy'
  if (strong) tone = ''
  return (
    <div className={`border px-5 py-4 ${strong ? 'border-brand-navy bg-brand-navy text-white' : 'border-gray-200 bg-white'}`}>
      <p className={`text-sm ${strong ? 'text-white/80' : 'text-gray-600'}`}>{label}</p>
      <p className={`mt-1 text-3xl font-bold tabular-nums ${tone}`}>
        {formatPrice(value)}
      </p>
    </div>
  )
}
