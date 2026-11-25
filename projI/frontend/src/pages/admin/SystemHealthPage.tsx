import { useQuery } from '@tanstack/react-query'
import { AdminPageHeader } from '../../components/admin/AdminPageHeader'
import { OutageTimeline } from '../../components/admin/health/OutageTimeline'
import { ResponseTimeChart } from '../../components/admin/health/ResponseTimeChart'
import { tableCard, tableHead, tableRow } from '../../components/admin/ui'
import { EmptyState, LoadError } from '../../components/operator/PageParts'
import { errorMessage, secondaryButton } from '../../components/operator/ui'
import { getHistory, getSystemHealth, listOutages, systemHealthKeys } from '../../services/systemHealth'
import type { ComponentHealth, ComponentStatus, Outage } from '../../types/systemHealth'
import { formatDay, PLATFORM_TIME_ZONE } from '../../utils/tripFormat'

/** The backend checks every 30 seconds; the page asks for the result as often (AC4). */
const REFRESH_MS = 30_000

const STATUS: Record<ComponentStatus, { label: string; colours: string }> = {
  UP: { label: 'Up', colours: 'bg-emerald-50 text-emerald-800' },
  DEGRADED: { label: 'Degraded', colours: 'bg-amber-50 text-amber-800' },
  UNKNOWN: { label: 'Unknown', colours: 'bg-gray-100 text-gray-700' },
  DOWN: { label: 'Down', colours: 'bg-red-50 text-red-800' },
}

const OVERALL: Record<ComponentStatus, string> = {
  UP: 'Every component is up.',
  DEGRADED: 'Every component answers, but some are slow.',
  UNKNOWN: 'Some components could not be checked.',
  DOWN: 'Some components are down.',
}

/** "10:00:30", in Lisbon time */
const timeWithSeconds = new Intl.DateTimeFormat('en-GB', {
  timeZone: PLATFORM_TIME_ZONE,
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
})

function when(instant: string): string {
  return `${formatDay(instant)}, ${timeWithSeconds.format(new Date(instant))}`
}

/** "2 h 5 min", "3 min", "40 s" */
function duration(fromInstant: string, toInstant: string): string {
  const seconds = Math.max(0, Math.round((new Date(toInstant).getTime() - new Date(fromInstant).getTime()) / 1000))
  if (seconds < 60) return `${seconds} s`
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return `${minutes} min`
  const hours = Math.floor(minutes / 60)
  return minutes % 60 === 0 ? `${hours} h` : `${hours} h ${minutes % 60} min`
}

/**
 * The health of the platform (SCRUM-46): whether each component (backend, database, Keycloak, payment gateway) is up,
 * since when, and why not, refreshed every 30 seconds; and when components were down. When a component goes down,
 * every admin also gets a notification.
 */
export function SystemHealthPage() {
  const health = useQuery({
    queryKey: systemHealthKeys.status,
    queryFn: ({ signal }) => getSystemHealth(signal),
    refetchInterval: REFRESH_MS,
    // A failed request means the backend did not answer: say so at once, not after the retries
    retry: false,
  })
  const outages = useQuery({
    queryKey: systemHealthKeys.outages,
    queryFn: ({ signal }) => listOutages(signal),
    refetchInterval: REFRESH_MS,
    retry: false,
  })
  const history = useQuery({
    queryKey: systemHealthKeys.history,
    queryFn: ({ signal }) => getHistory(signal),
    refetchInterval: REFRESH_MS,
    retry: false,
  })

  const refresh = () => {
    void health.refetch()
    void outages.refetch()
    void history.refetch()
  }


  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <AdminPageHeader
        title="System health"
        description="Whether each part of JoyRide answers. It is checked every 30 seconds, and this page follows on its own. When a component goes down, every admin is notified."
      >
        <button type="button" className={secondaryButton} onClick={refresh} disabled={health.isFetching}>
          {health.isFetching ? 'Checking…' : 'Refresh'}
        </button>
      </AdminPageHeader>

      {health.isPending && <p className="mt-6 text-sm text-gray-600">Checking the components…</p>}
      {health.isError && !health.data && (
        <LoadError title="The backend did not answer" error={health.error} onRetry={refresh} />
      )}
      {health.data && (
        <section aria-label="Components" aria-busy={health.isFetching}>
          {health.isError && (
            <p role="alert" className="mt-6 border border-red-300 bg-red-50 px-5 py-3 text-sm text-red-800">
              The backend did not answer ({errorMessage(health.error, 'no connection')}). What follows is from{' '}
              {when(health.data.checkedAt)}.
            </p>
          )}
          <OverallStatus status={health.data.status} checkedAt={health.data.checkedAt} />
          <ComponentsTable components={health.data.components} />
        </section>
      )}

      <section aria-labelledby="response-title" className="mt-12">
        <h2 id="response-title" className="text-xl font-bold text-brand-navy">
          Response time, last hour
        </h2>
        <p className="mt-1 text-sm text-gray-600">
          How long each component took to answer at each check. A line breaks where its component was down; the table
          above has the latest values.
        </p>
        {history.isError && (
          <LoadError title="Could not load the response times" error={history.error} onRetry={() => void history.refetch()} />
        )}
        {history.data && <ResponseTimeChart history={history.data} />}
      </section>

      <section aria-labelledby="outages-title" className="mt-12">
        <h2 id="outages-title" className="text-xl font-bold text-brand-navy">
          Outages
        </h2>
        <p className="mt-1 text-sm text-gray-600">When components went down and came back, newest first.</p>
        {/* The timeline ends at the last check, so it moves with the data, not with the clock of this computer */}
        {outages.data && health.data && (
          <OutageTimeline outages={outages.data} now={new Date(health.data.checkedAt).getTime()} />
        )}
        {outages.isError && (
          <LoadError title="Could not load the outages" error={outages.error} onRetry={() => void outages.refetch()} />
        )}
        {outages.data && outages.data.length === 0 && (
          <EmptyState title="No outages" text="No component has been down." />
        )}
        {outages.data && outages.data.length > 0 && <OutagesTable outages={outages.data} />}
      </section>
    </div>
  )
}

function StatusBadge({ status }: { status: ComponentStatus }) {
  return (
    <span className={`inline-block px-2.5 py-1 text-xs font-semibold ${STATUS[status].colours}`}>
      {STATUS[status].label}
    </span>
  )
}

function OverallStatus({ status, checkedAt }: { status: ComponentStatus; checkedAt: string }) {
  return (
    <div
      role="status"
      className="mt-6 flex flex-wrap items-center justify-between gap-4 border border-gray-200 border-l-4 border-l-brand-navy bg-white px-5 py-4"
    >
      <div className="flex items-center gap-3">
        <StatusBadge status={status} />
        <p className="font-semibold text-brand-navy">{OVERALL[status]}</p>
      </div>
      <p className="text-sm text-gray-600">
        Last checked <time dateTime={checkedAt}>{when(checkedAt)}</time> (Lisbon time)
      </p>
    </div>
  )
}

function ComponentsTable({ components }: { components: ComponentHealth[] }) {
  return (
    <div className={tableCard}>
      <table className="w-full text-left text-sm">
        <thead className={tableHead}>
          <tr>
            <th scope="col" className="px-5 py-3">Component</th>
            <th scope="col" className="px-5 py-3">Status</th>
            <th scope="col" className="px-5 py-3">Reason</th>
            <th scope="col" className="px-5 py-3">Since</th>
            <th scope="col" className="px-5 py-3">Last checked</th>
            <th scope="col" className="px-5 py-3 text-right">Response time</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {components.map((component) => (
            <tr key={component.component} className={tableRow}>
              <th scope="row" className="px-5 py-3 font-semibold text-brand-navy">{component.name}</th>
              <td className="px-5 py-3"><StatusBadge status={component.status} /></td>
              <td className="px-5 py-3 text-gray-700">{component.reason ?? '—'}</td>
              <td className="px-5 py-3 text-gray-700">
                <time dateTime={component.since}>{when(component.since)}</time>
              </td>
              <td className="px-5 py-3 text-gray-700">
                <time dateTime={component.checkedAt}>{when(component.checkedAt)}</time>
              </td>
              <td className="px-5 py-3 text-right text-gray-700 tabular-nums">
                {component.responseTimeMs === null ? '—' : `${component.responseTimeMs} ms`}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function OutagesTable({ outages }: { outages: Outage[] }) {
  return (
    <div className={tableCard}>
      <table className="w-full text-left text-sm">
        <thead className={tableHead}>
          <tr>
            <th scope="col" className="px-5 py-3">Component</th>
            <th scope="col" className="px-5 py-3">Went down</th>
            <th scope="col" className="px-5 py-3">Came back</th>
            <th scope="col" className="px-5 py-3">Down for</th>
            <th scope="col" className="px-5 py-3">Reason</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {outages.map((outage) => (
            <tr key={outage.id} className={tableRow}>
              <th scope="row" className="px-5 py-3 font-semibold text-brand-navy">{outage.name}</th>
              <td className="px-5 py-3 text-gray-700">
                <time dateTime={outage.startedAt}>{when(outage.startedAt)}</time>
              </td>
              <td className="px-5 py-3 text-gray-700">
                {outage.endedAt ? (
                  <time dateTime={outage.endedAt}>{when(outage.endedAt)}</time>
                ) : (
                  <StatusBadge status="DOWN" />
                )}
              </td>
              <td className="px-5 py-3 text-gray-700">
                {outage.endedAt ? duration(outage.startedAt, outage.endedAt) : 'Still down'}
              </td>
              <td className="px-5 py-3 text-gray-700">{outage.reason}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
