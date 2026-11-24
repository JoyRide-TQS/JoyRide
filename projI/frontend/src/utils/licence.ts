import type { LicenceCategory } from '../types/operator'
import { isoDay } from './tripFormat'

/** "Licence D", or "Boat licence": short enough for a table (forms show the backend's longer labels). */
export function licenceText(category: LicenceCategory): string {
  return category === 'BOAT' ? 'Boat licence' : `Licence ${category}`
}

/** "Licences B, D", "Licence D", or "Boat licence": all the categories a driver holds (SCRUM-56). */
export function licencesText(categories: LicenceCategory[]): string {
  const land = categories.filter((category) => category !== 'BOAT')
  const parts: string[] = []
  if (land.length > 0) parts.push(`${land.length === 1 ? 'Licence' : 'Licences'} ${land.join(', ')}`)
  if (categories.includes('BOAT')) parts.push(land.length > 0 ? 'boat licence' : 'Boat licence')
  return parts.join(' and ')
}

/** Today in Lisbon, YYYY-MM-DD: the backend refuses licences that expired before it (BR34). */
export function todayInLisbon(): string {
  return isoDay(new Date())
}

// A date without a time: read and shown in UTC, so it never moves a day with the browser's time zone
const dateFormat = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' })

/** "31 Dec 2030", from "2030-12-31". */
export function formatDate(isoDate: string): string {
  return dateFormat.format(new Date(`${isoDate}T00:00:00Z`))
}
