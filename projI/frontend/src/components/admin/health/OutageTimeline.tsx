import { useState } from 'react'
import type { Outage, SystemComponent } from '../../../types/systemHealth'
import { AXIS_INK, BASELINE, clock, COMPONENT_ORDER, DOWN_COLOUR, GRID, useWidth } from './chartParts'

const DAY_MS = 24 * 60 * 60 * 1000
const ROW = 36
const BAR = 16
const MARGIN = { top: 8, right: 16, bottom: 28, left: 128 }
/** A short outage is still drawn wide enough to see and to point at. */
const MIN_BAR = 4

const NAMES: Record<SystemComponent, string> = {
  BACKEND: 'Backend API',
  DATABASE: 'Database',
  KEYCLOAK: 'Keycloak',
  PAYMENT_GATEWAY: 'Payment gateway',
}

interface Placed {
  outage: Outage
  component: SystemComponent
  x: number
  width: number
}

/** "2 h 5 min", "3 min", "40 s" */
function duration(ms: number): string {
  const seconds = Math.max(0, Math.round(ms / 1000))
  if (seconds < 60) return `${seconds} s`
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return `${minutes} min`
  const hours = Math.floor(minutes / 60)
  return minutes % 60 === 0 ? `${hours} h` : `${hours} h ${minutes % 60} min`
}

/**
 * When each component was down in the last 24 hours (SCRUM-46 AC5): one row per component, one red bar per outage,
 * still growing while it lasts. Each bar answers the pointer and the keyboard with its times and reason; the outages
 * table below lists them too.
 */
export function OutageTimeline({ outages, now }: { outages: Outage[]; now: number }) {
  const [containerRef, width] = useWidth<HTMLDivElement>()
  const [active, setActive] = useState<Placed | null>(null)

  const start = now - DAY_MS
  const plotWidth = width - MARGIN.left - MARGIN.right
  const height = MARGIN.top + ROW * COMPONENT_ORDER.length + MARGIN.bottom
  const x = (time: number) => MARGIN.left + ((time - start) / DAY_MS) * plotWidth
  const rowY = (component: SystemComponent) => MARGIN.top + COMPONENT_ORDER.indexOf(component) * ROW

  const placed: Placed[] = outages.flatMap((outage) => {
    const from = new Date(outage.startedAt).getTime()
    const to = outage.endedAt ? new Date(outage.endedAt).getTime() : now
    if (to < start || from > now) return []
    const left = x(Math.max(from, start))
    const right = x(Math.min(to, now))
    return [{ outage, component: outage.component, x: left, width: Math.max(MIN_BAR, right - left) }]
  })

  // A tick every 6 hours, on the hour
  const firstTick = Math.ceil(start / (6 * 60 * 60 * 1000)) * 6 * 60 * 60 * 1000
  const ticks = Array.from({ length: 4 }, (_, i) => firstTick + i * 6 * 60 * 60 * 1000).filter((t) => t <= now)

  return (
    <div ref={containerRef} className="relative mt-4">
      <div className="flex items-center gap-2 text-sm text-gray-700">
        <svg width={16} height={10} aria-hidden="true" className="shrink-0">
          <rect width={16} height={10} rx={2} fill={DOWN_COLOUR} />
        </svg>
        Down
        {placed.length === 0 && <span className="ml-3 text-gray-600">No component was down in the last 24 hours.</span>}
      </div>
      <svg
        width={width}
        height={height}
        role="group"
        aria-label="Outages of each component in the last 24 hours"
        className="mt-2 block"
      >
        {ticks.map((tick) => (
          <g key={tick}>
            <line x1={x(tick)} x2={x(tick)} y1={MARGIN.top} y2={height - MARGIN.bottom} stroke={GRID} />
            <text x={x(tick)} y={height - 8} textAnchor="middle" fontSize={11} fill={AXIS_INK} className="tabular-nums">
              {clock(tick)}
            </text>
          </g>
        ))}
        <text x={width - MARGIN.right} y={height - 8} textAnchor="end" fontSize={11} fill={AXIS_INK}>
          Now
        </text>

        {COMPONENT_ORDER.map((component) => (
          <g key={component}>
            <text x={MARGIN.left - 12} y={rowY(component) + ROW / 2} dy="0.32em" textAnchor="end" fontSize={13} fill="#374151">
              {NAMES[component]}
            </text>
            <line
              x1={MARGIN.left}
              x2={width - MARGIN.right}
              y1={rowY(component) + ROW / 2}
              y2={rowY(component) + ROW / 2}
              stroke={BASELINE}
            />
          </g>
        ))}

        {placed.map((bar) => {
          const label = `${NAMES[bar.component]} down from ${clock(new Date(bar.outage.startedAt).getTime())}${
            bar.outage.endedAt ? ` to ${clock(new Date(bar.outage.endedAt).getTime())}` : ', still down'
          }: ${bar.outage.reason}`
          const isActive = active?.outage.id === bar.outage.id
          return (
            <g
              key={bar.outage.id}
              tabIndex={0}
              role="img"
              aria-label={label}
              className="cursor-default focus-visible:outline-none"
              onPointerEnter={() => setActive(bar)}
              onPointerLeave={() => setActive(null)}
              onFocus={() => setActive(bar)}
              onBlur={() => setActive(null)}
            >
              {/* A hit area taller than the bar */}
              <rect x={bar.x - 4} y={rowY(bar.component)} width={bar.width + 8} height={ROW} fill="transparent" />
              <rect
                x={bar.x}
                y={rowY(bar.component) + (ROW - BAR) / 2}
                width={bar.width}
                height={BAR}
                rx={4}
                fill={DOWN_COLOUR}
                stroke={isActive ? '#16243f' : 'none'}
                strokeWidth={2}
              />
            </g>
          )
        })}
      </svg>

      {active && <OutageTooltip bar={active} now={now} chartWidth={width} rowTop={rowY(active.component)} />}
    </div>
  )
}

function OutageTooltip({ bar, now, chartWidth, rowTop }: { bar: Placed; now: number; chartWidth: number; rowTop: number }) {
  const from = new Date(bar.outage.startedAt).getTime()
  const to = bar.outage.endedAt ? new Date(bar.outage.endedAt).getTime() : now
  const onRight = bar.x > chartWidth / 2
  return (
    <div
      role="status"
      className="pointer-events-none absolute z-10 min-w-48 border border-gray-200 bg-white px-3 py-2 text-sm shadow-sm"
      style={{ top: rowTop + ROW + 28, ...(onRight ? { right: chartWidth - bar.x - bar.width } : { left: bar.x }) }}
    >
      <p className="font-semibold text-brand-navy tabular-nums">
        {duration(to - from)}
        {bar.outage.endedAt ? '' : ' so far'}
      </p>
      <p className="text-gray-600">
        {NAMES[bar.component]} · {clock(from)}–{bar.outage.endedAt ? clock(to) : 'now'}
      </p>
      <p className="text-gray-600">{bar.outage.reason}</p>
    </div>
  )
}
