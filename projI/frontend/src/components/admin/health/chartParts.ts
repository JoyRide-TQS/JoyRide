import { useEffect, useState } from 'react'
import type { SystemComponent } from '../../../types/systemHealth'
import { PLATFORM_TIME_ZONE } from '../../../utils/tripFormat'

/**
 * Shared pieces of the System Health charts (SCRUM-46).
 *
 * Each component keeps its colour in every chart, whatever is shown (the colour follows the component, never its
 * position). The four are the first slots of a categorical palette checked for colour-blind readers (worst adjacent
 * pair ΔE 11.8 under protanopia); three of them are below 3:1 against white, so every value is also in the
 * components table and in the tooltips, and the legend always names the lines.
 */
export const COMPONENT_COLOURS: Record<SystemComponent, string> = {
  BACKEND: '#257de0',
  DATABASE: '#f47230',
  KEYCLOAK: '#00b894',
  PAYMENT_GATEWAY: '#f2a600',
}

export const COMPONENT_ORDER: SystemComponent[] = ['BACKEND', 'DATABASE', 'KEYCLOAK', 'PAYMENT_GATEWAY']

/** "Down" in the outage timeline: the status colour for critical, always with its label. */
export const DOWN_COLOUR = '#dc3c3d'

/** Chart chrome: hairline gridlines, the baseline and the secondary ink of the axes. */
export const GRID = '#e7e7e7'
export const BASELINE = '#c2c2c2'
export const AXIS_INK = '#666666'

/** "10:05", in Lisbon time */
const hourMinute = new Intl.DateTimeFormat('en-GB', {
  timeZone: PLATFORM_TIME_ZONE,
  hour: '2-digit',
  minute: '2-digit',
})

export function clock(ms: number): string {
  return hourMinute.format(new Date(ms))
}

/** "1 200 ms" stays "1,200 ms"; values under 10,000 in full. */
export function milliseconds(value: number): string {
  return `${value.toLocaleString('en-GB')} ms`
}

/** Round tick values from 0 up to at least max: steps of 1, 2 or 5 times a power of ten, about four of them. */
export function niceTicks(max: number, count = 4): number[] {
  const rough = Math.max(max, 1) / count
  const power = 10 ** Math.floor(Math.log10(rough))
  const step = [1, 2, 5, 10].map((factor) => factor * power).find((candidate) => candidate >= rough) ?? 10 * power
  const ticks: number[] = []
  for (let value = 0; value < max + step; value += step) {
    ticks.push(value)
    if (value >= max) break
  }
  return ticks
}

/**
 * The width of an element, followed as it changes (the charts fill their column). A callback ref, so it follows the
 * element even when the chart replaces its placeholder.
 */
export function useWidth<T extends HTMLElement>(fallback = 720) {
  const [element, setElement] = useState<T | null>(null)
  const [width, setWidth] = useState(fallback)
  useEffect(() => {
    if (!element) return
    const observer = new ResizeObserver(([entry]) => setWidth(Math.max(320, Math.floor(entry.contentRect.width))))
    observer.observe(element)
    return () => observer.disconnect()
  }, [element])
  return [setElement, width] as const
}
