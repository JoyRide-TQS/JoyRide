import type { ItineraryTrip } from '../types/itinerary'

/** Minutes between the end of a trip and the start of the next one. */
export function minutesBetween(trip: ItineraryTrip, next: ItineraryTrip): number {
  return Math.round((new Date(next.startTime).getTime() - new Date(trip.endTime).getTime()) / 60_000)
}

/** "45 min", "2 h 10 min" or "1 day 2 h": the time to get from one trip to the next. */
export function formatGap(minutes: number): string {
  const days = Math.floor(minutes / (24 * 60))
  const hours = Math.floor((minutes % (24 * 60)) / 60)
  const rest = minutes % 60
  const parts = [days > 0 && `${days} ${days === 1 ? 'day' : 'days'}`, hours > 0 && `${hours} h`, rest > 0 && `${rest} min`]
  return parts.filter(Boolean).join(' ') || '0 min'
}
