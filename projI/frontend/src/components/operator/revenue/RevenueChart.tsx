import type { RevenueDay } from '../../../types/operator'
import { dayLabel, daysBetween } from '../../../utils/revenueDays'
import { formatPrice } from '../../../utils/tripFormat'

const BAR = 10
const GAP = 2
const HEIGHT = 160

/**
 * AC1: the revenue of each day of the period as bars, days without money as gaps; a day with more refunded than
 * received goes below the line (AC6). Each bar names its day and amounts on hover; the table under the chart has the
 * same numbers as text.
 */
export function RevenueChart({ from, to, days }: { from: string; to: string; days: RevenueDay[] }) {
  const period = daysBetween(from, to)
  const byDay = new Map(days.map((day) => [day.day, day]))
  const highest = Math.max(0, ...days.map((day) => day.revenue))
  const lowest = Math.min(0, ...days.map((day) => day.revenue))
  const range = highest - lowest || 1
  const zero = (highest / range) * HEIGHT
  const width = period.length * (BAR + GAP)

  return (
    <figure className="mt-4 border border-gray-200 bg-white p-5">
      <svg
        viewBox={`0 0 ${width} ${HEIGHT}`}
        preserveAspectRatio="none"
        role="img"
        aria-label={`Revenue by day from ${dayLabel(from)} to ${dayLabel(to)}`}
        className="h-40 w-full"
      >
        <line x1={0} x2={width} y1={zero} y2={zero} className="stroke-gray-300" strokeWidth={1} />
        {period.map((day, index) => {
          const found = byDay.get(day)
          if (!found || found.revenue === 0) return null
          const height = (Math.abs(found.revenue) / range) * HEIGHT
          const negative = found.revenue < 0
          return (
            <rect
              key={day}
              x={index * (BAR + GAP)}
              y={negative ? zero : zero - height}
              width={BAR}
              height={Math.max(height, 1)}
              className={negative ? 'fill-red-600' : 'fill-brand-navy'}
            >
              <title>
                {`${dayLabel(day)}: ${formatPrice(found.revenue)} (received ${formatPrice(found.received)}, refunded ${formatPrice(found.refunded)})`}
              </title>
            </rect>
          )
        })}
      </svg>
      <figcaption className="mt-2 flex justify-between text-xs text-gray-500">
        <span>{dayLabel(from)}</span>
        <span>{dayLabel(to)}</span>
      </figcaption>
    </figure>
  )
}
