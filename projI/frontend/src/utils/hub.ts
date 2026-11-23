import type { Hub } from '../types/operator'

/** "09:00 – 19:00", or "20:00 – 02:00 (next day)" for a hub that closes after midnight. */
export function openingHoursText(hub: Hub): string {
  const nextDay = hub.closingHours < hub.openingHours ? ' (next day)' : ''
  return `${hub.openingHours} – ${hub.closingHours}${nextDay}`
}
