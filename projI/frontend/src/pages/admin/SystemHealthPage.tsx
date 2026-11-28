import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { AdminPageHeader } from '../../components/admin/AdminPageHeader'
import { OutageStrip } from '../../components/admin/health/OutageStrip'
import { Sparkline } from '../../components/admin/health/Sparkline'
import { WindowPicker } from '../../components/admin/health/WindowPicker'
import { tableCard, tableHead, tableRow } from '../../components/admin/ui'
import { EmptyState, LoadError } from '../../components/shared/PageParts'
import { secondaryButton } from '../../components/shared/ui'
import { useNow } from '../../hooks/useNow'
import { getHistory, getSystemHealth, listOutages, systemHealthKeys } from '../../services/systemHealth'
import type { ComponentHealth, ComponentStatus, HealthHistory, HistoryWindow, Outage } from '../../types/systemHealth'
import { ago, dayAndTime, fullTime, percentile95, span, windowPhrase } from '../../utils/healthFormat'
import { apiErrorMessage } from '../../services/ApiError'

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

/**
 * The health of the platform (SCRUM-46): whether each component answers, since when, and why not; its response time
 * and its outages over one window (1 h, 24 h or 7 days), chosen once for the whole page; and the list of outages.
 * Refreshed every 30 seconds.
 */
export function SystemHealthPage() {
  const [window, setWindow] = useState<HistoryWindow>('HOUR')
  const now = useNow(1000)

  const health = useQuery({
    queryKey: systemHealthKeys.status,
    queryFn: ({ signal }) => getSystemHealth(signal),
    refetchInterval: REFRESH_MS,
    // A failed request means the backend did not answer: say so at once, not after the retries
    retry: false,
  })
  const history = useQuery({
    queryKey: systemHealthKeys.history(window),
    queryFn: ({ signal }) => getHistory(window, signal),
    refetchInterval: REFRESH_MS,
    retry: false,
  })
  const outages = useQuery({
    queryKey: systemHealthKeys.outages(window),
    queryFn: ({ signal }) => listOutages(window, signal),
    refetchInterval: REFRESH_MS,
    retry: false,
  })

  const refresh = () => {
    void health.refetch()
    void history.refetch()
    void outages.refetch()
  }

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <AdminPageHeader title="System health" description="Whether each part of JoyRide answers, checked every 30 seconds.">
        <button type="button" className={secondaryButton} onClick={refresh} disabled={health.isFetching}>
          {health.isFetching ? 'Checking…' : 'Refresh'}
        </button>
      </AdminPageHeader>

      {health.isPending && <p className="mt-6 text-sm text-gray-600">Checking the components…</p>}
      {health.isError && !health.data && (
        <LoadError title="The backend did not answer" error={health.error} onRetry={refresh} />
      )}
      {health.data && (
        <>
          {health.isError && (
            <p role="alert" className="mt-6 border border-red-300 bg-red-50 px-5 py-3 text-sm text-red-800">
              The backend did not answer ({apiErrorMessage(health.error, 'no connection')}). This is the last check, from{' '}
              {ago(health.data.checkedAt, now)}.
            </p>
          )}
          <div
            role="status"
            className="mt-6 flex flex-wrap items-center justify-between gap-4 border border-gray-200 border-l-4 border-l-brand-navy bg-white px-5 py-4"
          >
            <div className="flex items-center gap-3">
              <StatusBadge status={health.data.status} />
              <p className="font-semibold text-brand-navy">{OVERALL[health.data.status]}</p>
            </div>
            <p className="text-sm text-gray-600">
              Checked{' '}
              <time dateTime={health.data.checkedAt} title={fullTime(health.data.checkedAt)}>
                {ago(health.data.checkedAt, now)}
              </time>
            </p>
          </div>
        </>
      )}

      <div className="mt-8 flex flex-wrap items-center justify-between gap-4">
        <h2 className="text-xl font-bold text-brand-navy">Components</h2>
        <WindowPicker value={window} onChange={setWindow} />
      </div>
      <p className="mt-1 text-sm text-gray-600">Response time and outages over {windowPhrase(window)}.</p>
      {health.data && (
        <ComponentsTable
          components={health.data.components}
          history={history.data}
          outages={outages.data ?? []}
          now={now}
        />
      )}

      <section aria-labelledby="outages-title" className="mt-10">
        <h2 id="outages-title" className="text-xl font-bold text-brand-navy">
          Outages
        </h2>
        <p className="mt-1 text-sm text-gray-600">Newest first, over {windowPhrase(window)}.</p>
        {outages.isError && (
          <LoadError title="Could not load the outages" error={outages.error} onRetry={() => void outages.refetch()} />
        )}
        {outages.data && outages.data.length === 0 && (
          <EmptyState title="No outages" text={`No component was down in ${windowPhrase(window)}.`} />
        )}
        {outages.data && outages.data.length > 0 && <OutagesTable outages={outages.data} now={now} />}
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

function ComponentsTable({
  components,
  history,
  outages,
  now,
}: {
  components: ComponentHealth[]
  history: HealthHistory | undefined
  outages: Outage[]
  now: number
}) {
  // The reason only matters when something is wrong: no empty column while everything is up
  const anyReason = components.some((component) => component.reason)
  return (
    <div className={tableCard}>
      <table className="w-full min-w-[56rem] text-left text-sm">
        <thead className={tableHead}>
          <tr>
            <th scope="col" className="px-5 py-3">Component</th>
            <th scope="col" className="px-5 py-3">Status</th>
            <th scope="col" className="px-5 py-3">Response time</th>
            <th scope="col" className="px-5 py-3">Outages</th>
            {anyReason && <th scope="col" className="px-5 py-3">Reason</th>}
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {components.map((component) => (
            <tr key={component.component} className={tableRow}>
              <th scope="row" className="px-5 py-3 font-semibold text-brand-navy">{component.name}</th>
              <td className="px-5 py-3">
                <div className="flex items-center gap-2">
                  <StatusBadge status={component.status} />
                  <time dateTime={component.since} title={`Since ${fullTime(component.since)}`} className="text-gray-600">
                    for {span(now - Date.parse(component.since))}
                  </time>
                </div>
              </td>
              <td className="px-5 py-3">
                <ResponseTimeCell component={component} history={history} />
              </td>
              <td className="px-5 py-3">
                <OutagesCell
                  outages={outages.filter((outage) => outage.component === component.component)}
                  history={history}
                  now={now}
                />
              </td>
              {anyReason && <td className="px-5 py-3 text-gray-700">{component.reason ?? ''}</td>}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** The component's response times over the window (a sparkline) and, beside it, the latest and the 95th percentile. */
function ResponseTimeCell({ component, history }: { component: ComponentHealth; history: HealthHistory | undefined }) {
  if (!history) return <span className="text-gray-400">…</span>
  const values = history.buckets.map(
    (bucket) => bucket.components.find((each) => each.component === component.component)?.averageMs ?? null,
  )
  const known = values.filter((value): value is number => value !== null)
  if (known.length === 0) return <span className="text-gray-500">No answers yet</span>
  const max = Math.max(...known)
  const p95 = percentile95(known)
  return (
    <div className="flex items-center gap-3">
      <Sparkline values={values} />
      <div className="text-xs leading-5 text-gray-600 tabular-nums">
        <p>
          <span className="text-sm font-semibold text-brand-navy">
            {component.responseTimeMs === null ? '—' : `${component.responseTimeMs} ms`}
          </span>{' '}
          now
        </p>
        <p title={`The slowest: ${max} ms`}>
          95% under {p95} ms{max > p95 * 1.25 ? ` · peak ${max} ms` : ''}
        </p>
      </div>
    </div>
  )
}

function OutagesCell({ outages, history, now }: { outages: Outage[]; history: HealthHistory | undefined; now: number }) {
  if (!history) return <span className="text-gray-400">…</span>
  const downMs = outages.reduce((total, outage) => {
    const start = Math.max(Date.parse(outage.startedAt), Date.parse(history.from))
    const end = outage.endedAt ? Date.parse(outage.endedAt) : now
    return total + Math.max(0, end - start)
  }, 0)
  return (
    <div className="flex items-center gap-3">
      <OutageStrip outages={outages} from={history.from} to={history.to} />
      <span className={`text-xs ${outages.length > 0 ? 'font-semibold text-red-700' : 'text-gray-600'}`}>
        {outages.length === 0
          ? 'None'
          : `${outages.length} ${outages.length === 1 ? 'outage' : 'outages'} · ${span(downMs)} down`}
      </span>
    </div>
  )
}

function OutagesTable({ outages, now }: { outages: Outage[]; now: number }) {
  return (
    <div className={tableCard}>
      <table className="w-full min-w-[48rem] text-left text-sm">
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
          {outages.map((outage) => {
            const down = Date.parse(outage.startedAt)
            const back = outage.endedAt ? Date.parse(outage.endedAt) : now
            return (
              <tr key={outage.id} className={tableRow}>
                <th scope="row" className="px-5 py-3 font-semibold text-brand-navy">{outage.name}</th>
                <td className="px-5 py-3 text-gray-700">
                  <time dateTime={outage.startedAt} title={fullTime(outage.startedAt)}>
                    {dayAndTime(outage.startedAt)}
                  </time>
                </td>
                <td className="px-5 py-3 text-gray-700">
                  {outage.endedAt ? (
                    <time dateTime={outage.endedAt} title={fullTime(outage.endedAt)}>
                      {dayAndTime(outage.endedAt)}
                    </time>
                  ) : (
                    <StatusBadge status="DOWN" />
                  )}
                </td>
                <td className="px-5 py-3 text-gray-700">
                  {span(back - down)}
                  {outage.endedAt ? '' : ' so far'}
                </td>
                <td className="px-5 py-3 text-gray-700">{outage.reason}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
