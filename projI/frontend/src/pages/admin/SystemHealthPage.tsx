import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { AdminPageHeader } from '../../components/admin/AdminPageHeader'
import { ComponentsTable } from '../../components/admin/health/ComponentsTable'
import { HealthBadge } from '../../components/admin/health/HealthBadge'
import { OutagesTable } from '../../components/admin/health/OutagesTable'
import { WindowPicker } from '../../components/admin/health/WindowPicker'
import { EmptyState, LoadError } from '../../components/shared/PageParts'
import { secondaryButton } from '../../components/shared/ui'
import { useNow } from '../../hooks/useNow'
import { getHistory, getSystemHealth, listOutages, systemHealthKeys } from '../../services/systemHealth'
import type { ComponentStatus, HistoryWindow } from '../../types/systemHealth'
import { ago, fullTime, windowPhrase } from '../../utils/healthFormat'
import { apiErrorMessage } from '../../services/ApiError'

/** The backend checks every 30 seconds; the page asks for the result as often (AC4). */
const REFRESH_MS = 30_000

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
              <HealthBadge status={health.data.status} />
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
