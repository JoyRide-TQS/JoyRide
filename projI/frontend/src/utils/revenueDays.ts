import { formatDay } from './tripFormat'

/** yyyy-MM-dd of every day from `from` to `to`, both included (days of the calendar, no time zone involved). */
export function daysBetween(from: string, to: string): string[] {
  const days: string[] = []
  const end = Date.parse(`${to}T00:00:00Z`)
  for (let day = Date.parse(`${from}T00:00:00Z`); day <= end; day += 86_400_000) {
    days.push(new Date(day).toISOString().slice(0, 10))
  }
  return days
}

/** A yyyy-MM-dd day as "Tue, 1 Dec" (noon UTC is the same day in Lisbon, winter and summer). */
export function dayLabel(day: string): string {
  return formatDay(`${day}T12:00:00Z`)
}
