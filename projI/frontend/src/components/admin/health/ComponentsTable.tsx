import type { ComponentHealth, HealthHistory, Outage } from '../../../types/systemHealth'
import { fullTime, percentile95, span } from '../../../utils/healthFormat'
import { tableCard, tableHead, tableRow } from '../ui'
import { HealthBadge } from './HealthBadge'
import { OutageStrip } from './OutageStrip'
import { Sparkline } from './Sparkline'

/** Each component's status and since when, its response time and its outages over the window, and why it fails. */
export function ComponentsTable({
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
                  <HealthBadge status={component.status} />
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
