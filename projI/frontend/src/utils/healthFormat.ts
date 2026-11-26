import type { HistoryWindow } from '../types/systemHealth'
import { formatDay, PLATFORM_TIME_ZONE } from './tripFormat'

/** The windows of the System Health page, in the order of its selector. */
export const HISTORY_WINDOWS: { value: HistoryWindow; label: string; phrase: string }[] = [
  { value: 'HOUR', label: '1 h', phrase: 'the last hour' },
  { value: 'DAY', label: '24 h', phrase: 'the last 24 hours' },
  { value: 'WEEK', label: '7 days', phrase: 'the last 7 days' },
]

export function windowPhrase(window: HistoryWindow): string {
  return HISTORY_WINDOWS.find((each) => each.value === window)?.phrase ?? ''
}

/** A length of time, short: "40 s", "38 min", "2 h 5 min", "3 d 4 h". */
export function span(ms: number): string {
  const seconds = Math.max(0, Math.round(ms / 1000))
  if (seconds < 60) return `${seconds} s`
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return `${minutes} min`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return minutes % 60 === 0 ? `${hours} h` : `${hours} h ${minutes % 60} min`
  const days = Math.floor(hours / 24)
  return hours % 24 === 0 ? `${days} d` : `${days} d ${hours % 24} h`
}

/** "5 s ago", from an instant and now (in milliseconds); "just now" for anything under a second or in the future. */
export function ago(instant: string, now: number): string {
  const ms = now - Date.parse(instant)
  return ms < 1000 ? 'just now' : `${span(ms)} ago`
}

const timeWithSeconds = new Intl.DateTimeFormat('en-GB', {
  timeZone: PLATFORM_TIME_ZONE,
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
})

const hourMinute = new Intl.DateTimeFormat('en-GB', { timeZone: PLATFORM_TIME_ZONE, hour: '2-digit', minute: '2-digit' })

/** The full date and time, in Lisbon, for hints: "Tue, 1 Dec, 10:00:30 (Lisbon time)". */
export function fullTime(instant: string): string {
  return `${formatDay(instant)}, ${timeWithSeconds.format(new Date(instant))} (Lisbon time)`
}

/** "Tue, 1 Dec, 10:05", in Lisbon. */
export function dayAndTime(instant: string): string {
  return `${formatDay(instant)}, ${hourMinute.format(new Date(instant))}`
}

/** The value below which 95% of these numbers are (nearest rank); 0 when there are none. */
export function percentile95(values: number[]): number {
  if (values.length === 0) return 0
  const sorted = [...values].sort((a, b) => a - b)
  return sorted[Math.min(sorted.length - 1, Math.ceil(0.95 * sorted.length) - 1)]
}
