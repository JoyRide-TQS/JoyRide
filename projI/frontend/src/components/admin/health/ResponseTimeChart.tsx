import { useState, type KeyboardEvent, type PointerEvent } from 'react'
import type { SystemHealth } from '../../../types/systemHealth'
import {
  AXIS_INK,
  BASELINE,
  clock,
  COMPONENT_COLOURS,
  COMPONENT_ORDER,
  GRID,
  milliseconds,
  niceTicks,
  useWidth,
} from './chartParts'

const HEIGHT = 240
const MARGIN = { top: 16, right: 16, bottom: 28, left: 64 }

/** A component slower than this is DEGRADED (joyride.health.degraded-after). */
const DEGRADED_AFTER_MS = 2000

/** Only checks the component answered have a response time to draw; the line breaks where it was down. */
function answered(status: string) {
  return status === 'UP' || status === 'DEGRADED'
}

/**
 * How long each component took to answer at each check of the last hour (SCRUM-46), one 2px line per component on
 * one axis, with the 2-second limit above which a component is DEGRADED. A vertical hairline follows the pointer (or
 * the arrow keys) to the nearest check, and the tooltip lists every component at that check.
 */
export function ResponseTimeChart({ history }: { history: SystemHealth[] }) {
  const [containerRef, width] = useWidth<HTMLDivElement>()
  const [active, setActive] = useState<number | null>(null)

  if (history.length < 2) {
    return (
      <div ref={containerRef} className="mt-4 border border-dashed border-gray-300 px-6 py-10 text-center text-sm text-gray-600">
        The chart fills in as the components are checked, every 30 seconds.
      </div>
    )
  }

  const times = history.map((check) => new Date(check.checkedAt).getTime())
  const first = times[0]
  const last = times[times.length - 1]
  const values = history.flatMap((check) =>
    check.components.filter((c) => answered(c.status) && c.responseTimeMs !== null).map((c) => c.responseTimeMs!),
  )
  // The scale follows the data, so fast components stay readable; the 2-second limit shows once values come near it
  const ticks = niceTicks(Math.max(1, ...values) * 1.1)
  const top = ticks[ticks.length - 1]
  const showLimit = top >= DEGRADED_AFTER_MS

  const plotWidth = width - MARGIN.left - MARGIN.right
  const plotHeight = HEIGHT - MARGIN.top - MARGIN.bottom
  const x = (time: number) => MARGIN.left + ((time - first) / Math.max(1, last - first)) * plotWidth
  const y = (value: number) => MARGIN.top + plotHeight - (value / top) * plotHeight

  const paths = COMPONENT_ORDER.map((component) => {
    let d = ''
    let drawing = false
    history.forEach((check, index) => {
      const health = check.components.find((c) => c.component === component)
      if (health && answered(health.status) && health.responseTimeMs !== null) {
        d += `${drawing ? 'L' : 'M'}${x(times[index]).toFixed(1)},${y(health.responseTimeMs).toFixed(1)}`
        drawing = true
      } else {
        drawing = false
      }
    })
    return { component, d }
  })

  const xTicks = Array.from({ length: 5 }, (_, i) => first + ((last - first) * i) / 4)

  const nearest = (clientX: number, element: SVGSVGElement) => {
    const left = element.getBoundingClientRect().left
    const pointer = clientX - left
    let best = 0
    times.forEach((time, index) => {
      if (Math.abs(x(time) - pointer) < Math.abs(x(times[best]) - pointer)) best = index
    })
    return best
  }

  const onPointerMove = (event: PointerEvent<SVGSVGElement>) => setActive(nearest(event.clientX, event.currentTarget))
  const onKeyDown = (event: KeyboardEvent<SVGSVGElement>) => {
    if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
      event.preventDefault()
      const step = event.key === 'ArrowLeft' ? -1 : 1
      setActive((current) => Math.min(history.length - 1, Math.max(0, (current ?? history.length - 1) + step)))
    } else if (event.key === 'Escape') {
      setActive(null)
    }
  }

  const activeCheck = active === null ? null : history[active]
  const activeX = active === null ? 0 : x(times[active])

  return (
    <div ref={containerRef} className="relative mt-4">
      <Legend />
      <svg
        width={width}
        height={HEIGHT}
        role="img"
        aria-label={`Response time of each component over the last ${history.length} checks; use the arrow keys to read each check`}
        tabIndex={0}
        className="mt-2 block touch-none focus-visible:outline-2 focus-visible:outline-brand-navy"
        onPointerMove={onPointerMove}
        onPointerLeave={() => setActive(null)}
        onFocus={() => setActive((current) => current ?? history.length - 1)}
        onBlur={() => setActive(null)}
        onKeyDown={onKeyDown}
      >
        {ticks.map((tick) => (
          <g key={tick}>
            <line x1={MARGIN.left} x2={width - MARGIN.right} y1={y(tick)} y2={y(tick)} stroke={tick === 0 ? BASELINE : GRID} />
            <text x={MARGIN.left - 8} y={y(tick)} dy="0.32em" textAnchor="end" fontSize={11} fill={AXIS_INK} className="tabular-nums">
              {milliseconds(tick)}
            </text>
          </g>
        ))}
        {xTicks.map((time) => (
          <text key={time} x={x(time)} y={HEIGHT - 8} textAnchor="middle" fontSize={11} fill={AXIS_INK} className="tabular-nums">
            {clock(time)}
          </text>
        ))}

        {/* The limit above which a component is DEGRADED, or a note that every value is far below it */}
        {showLimit ? (
          <>
            <line x1={MARGIN.left} x2={width - MARGIN.right} y1={y(DEGRADED_AFTER_MS)} y2={y(DEGRADED_AFTER_MS)} stroke={AXIS_INK} />
            <text x={width - MARGIN.right} y={y(DEGRADED_AFTER_MS) - 6} textAnchor="end" fontSize={11} fill={AXIS_INK}>
              Degraded above 2 s
            </text>
          </>
        ) : (
          <text x={width - MARGIN.right} y={MARGIN.top + 4} textAnchor="end" fontSize={11} fill={AXIS_INK}>
            All well under the 2 s limit
          </text>
        )}

        {paths.map(({ component, d }) => (
          <path key={component} d={d} fill="none" stroke={COMPONENT_COLOURS[component]} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
        ))}

        {activeCheck && (
          <g pointerEvents="none">
            <line x1={activeX} x2={activeX} y1={MARGIN.top} y2={MARGIN.top + plotHeight} stroke={BASELINE} />
            {activeCheck.components.map((health) =>
              answered(health.status) && health.responseTimeMs !== null ? (
                <circle
                  key={health.component}
                  cx={activeX}
                  cy={y(health.responseTimeMs)}
                  r={4}
                  fill={COMPONENT_COLOURS[health.component]}
                  stroke="#ffffff"
                  strokeWidth={2}
                />
              ) : null,
            )}
          </g>
        )}
      </svg>

      {activeCheck && <Tooltip check={activeCheck} left={activeX} chartWidth={width} />}
    </div>
  )
}

function Legend() {
  return (
    <ul aria-label="Components" className="flex flex-wrap gap-x-5 gap-y-1 text-sm text-gray-700">
      {COMPONENT_ORDER.map((component) => (
        <li key={component} className="flex items-center gap-2">
          <svg width={16} height={12} aria-hidden="true" className="shrink-0">
            <line x1={1} x2={15} y1={6} y2={6} stroke={COMPONENT_COLOURS[component]} strokeWidth={2} strokeLinecap="round" />
          </svg>
          {NAMES[component]}
        </li>
      ))}
    </ul>
  )
}

const NAMES = {
  BACKEND: 'Backend API',
  DATABASE: 'Database',
  KEYCLOAK: 'Keycloak',
  PAYMENT_GATEWAY: 'Payment gateway',
} as const

/** Every component at one check: the value first, the name after it. */
function Tooltip({ check, left, chartWidth }: { check: SystemHealth; left: number; chartWidth: number }) {
  // Keep it inside the chart: to the left of the hairline on the right half
  const onRight = left > chartWidth / 2
  return (
    <div
      role="status"
      className="pointer-events-none absolute top-8 z-10 min-w-48 border border-gray-200 bg-white px-3 py-2 text-sm shadow-sm"
      style={onRight ? { right: chartWidth - left + 12 } : { left: left + 12 }}
    >
      <p className="text-xs text-gray-600">{clock(new Date(check.checkedAt).getTime())}</p>
      <ul className="mt-1 space-y-0.5">
        {COMPONENT_ORDER.map((component) => {
          const health = check.components.find((c) => c.component === component)
          if (!health) return null
          const value =
            answered(health.status) && health.responseTimeMs !== null
              ? milliseconds(health.responseTimeMs)
              : health.status === 'DOWN'
                ? 'Down'
                : 'Not checked'
          return (
            <li key={component} className="flex items-center gap-2">
              <svg width={12} height={12} aria-hidden="true" className="shrink-0">
                <line x1={1} x2={11} y1={6} y2={6} stroke={COMPONENT_COLOURS[component]} strokeWidth={2} strokeLinecap="round" />
              </svg>
              <span className="font-semibold text-brand-navy tabular-nums">{value}</span>
              <span className="text-gray-600">{health.name}</span>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
