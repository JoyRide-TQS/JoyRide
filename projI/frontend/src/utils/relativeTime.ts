import { formatLongDay, isoDay, PLATFORM_TIME_ZONE } from './tripFormat'

const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

const hourFormat = new Intl.DateTimeFormat('en-GB', { timeZone: PLATFORM_TIME_ZONE, hour: 'numeric', hourCycle: 'h23' })

/** "45 min", "2 h", "2 h 30 min", "3 days": a length of time, rounded to what a person would say. */
export function formatSpan(millis: number): string {
  const minutes = Math.max(1, Math.round(Math.abs(millis) / MINUTE))
  if (minutes < 60) return `${minutes} min`
  if (minutes < 24 * 60) {
    const hours = Math.floor(minutes / 60)
    const rest = minutes % 60
    // Past a few hours the minutes no longer matter
    return rest === 0 || hours >= 3 ? `${hours} h` : `${hours} h ${rest} min`
  }
  const days = Math.round(Math.abs(millis) / DAY)
  return days === 1 ? '1 day' : `${days} days`
}

/** "in 2 h", "5 min ago", "just now". */
export function formatRelative(instant: string | Date, now: Date): string {
  const diff = new Date(instant).getTime() - now.getTime()
  if (Math.abs(diff) < MINUTE) return 'just now'
  return diff > 0 ? `in ${formatSpan(diff)}` : `${formatSpan(diff)} ago`
}

/** "Today", "Tomorrow" or "Thursday 3 December 2026", in Lisbon time. */
export function dayHeading(instant: string | Date, now: Date): string {
  const day = isoDay(instant)
  if (day === isoDay(now)) return 'Today'
  // The calendar day after today's, whatever the length of today (23 or 25 hours when the clocks change)
  const tomorrow = new Date(`${isoDay(now)}T00:00:00Z`)
  tomorrow.setUTCDate(tomorrow.getUTCDate() + 1)
  if (day === tomorrow.toISOString().slice(0, 10)) return 'Tomorrow'
  return formatLongDay(instant)
}

/** "Good morning", "Good afternoon" or "Good evening", by the time of day in Lisbon. */
export function greeting(now: Date): string {
  const hour = Number(hourFormat.format(now))
  if (hour < 12) return 'Good morning'
  if (hour < 19) return 'Good afternoon'
  return 'Good evening'
}
