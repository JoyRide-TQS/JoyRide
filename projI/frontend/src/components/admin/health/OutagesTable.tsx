import type { Outage } from '../../../types/systemHealth'
import { dayAndTime, fullTime, span } from '../../../utils/healthFormat'
import { tableCard, tableHead, tableRow } from '../ui'
import { HealthBadge } from './HealthBadge'

/** The outages of the window, newest first: when each component went down and came back, and why. */
export function OutagesTable({ outages, now }: { outages: Outage[]; now: number }) {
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
                    <HealthBadge status="DOWN" />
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
