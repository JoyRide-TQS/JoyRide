import { PLATFORM_TIME_ZONE } from './tripFormat'

/**
 * Trips are scheduled in Portuguese time, wherever the operator is. A datetime-local input gives a wall-clock time
 * with no time zone ("2026-12-02T16:00"); these helpers read and write it as Lisbon time.
 */

const wallClockFormat = new Intl.DateTimeFormat('en-CA', {
  timeZone: PLATFORM_TIME_ZONE,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

const LOCAL_PATTERN = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})$/

/** The Lisbon wall-clock time of an instant, as a datetime-local value: "2026-12-02T16:00". */
export function toLisbonLocal(instant: Date): string {
  const parts = Object.fromEntries(wallClockFormat.formatToParts(instant).map((part) => [part.type, part.value]))
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`
}

/** The wall-clock value read as if it were UTC, in milliseconds. */
function asUtcMillis(local: string): number | null {
  const match = LOCAL_PATTERN.exec(local)
  if (!match) return null
  const [, year, month, day, hour, minute] = match.map(Number)
  return Date.UTC(year, month - 1, day, hour, minute)
}

/** How far Lisbon is ahead of UTC at this instant, in milliseconds (0 in winter, 1 hour in summer). */
function lisbonOffset(millis: number): number {
  return (asUtcMillis(toLisbonLocal(new Date(millis))) ?? millis) - Math.floor(millis / 60_000) * 60_000
}

/** The instant of a Lisbon wall-clock time ("2026-12-02T16:00"), or null for an incomplete value. */
export function fromLisbonLocal(local: string): Date | null {
  const wallClock = asUtcMillis(local)
  if (wallClock === null) return null
  // The offset depends on the instant itself (summer time), so it is guessed, then checked once more
  const guess = wallClock - lisbonOffset(wallClock)
  return new Date(wallClock - lisbonOffset(guess))
}
