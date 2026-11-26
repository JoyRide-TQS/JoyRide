import type { Outage } from '../../../types/systemHealth'
import { dayAndTime, span } from '../../../utils/healthFormat'

const WIDTH = 160
const HEIGHT = 8
/** A short outage is still drawn wide enough to see. */
const MIN_WIDTH = 3

/**
 * When one component was down in the window (SCRUM-46): a thin grey bar from the start of the window to now, red where
 * it was down. Each red part has a hint with its times and reason; the outages table lists them too.
 */
export function OutageStrip({ outages, from, to }: { outages: Outage[]; from: string; to: string }) {
  const start = Date.parse(from)
  const end = Date.parse(to)
  const x = (time: number) => ((Math.min(Math.max(time, start), end) - start) / (end - start)) * WIDTH

  return (
    <svg width={WIDTH} height={HEIGHT} aria-hidden="true" className="shrink-0">
      <rect width={WIDTH} height={HEIGHT} rx={2} fill="#e5e7eb" />
      {outages.map((outage) => {
        const down = Date.parse(outage.startedAt)
        const back = outage.endedAt ? Date.parse(outage.endedAt) : end
        const left = Math.min(x(down), WIDTH - MIN_WIDTH)
        return (
          <rect key={outage.id} x={left} width={Math.max(MIN_WIDTH, x(back) - left)} height={HEIGHT} rx={2} fill="#dc2626">
            <title>
              {`Down ${dayAndTime(outage.startedAt)} – ${outage.endedAt ? dayAndTime(outage.endedAt) : 'now'} (${span(back - down)}): ${outage.reason}`}
            </title>
          </rect>
        )
      })}
    </svg>
  )
}
