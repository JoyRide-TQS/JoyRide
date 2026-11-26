import type { VehicleType } from '../types/trip'

/** Trips run in Portugal, so dates and times are always shown in Portuguese time, wherever the tourist is. */
export const PLATFORM_TIME_ZONE = 'Europe/Lisbon'

/** Labels of the vehicle types with a special spelling; others come from their code (see vehicleLabel). */
const VEHICLE_LABELS: Record<string, string> = {
  TUKTUK: 'Tuk-tuk',
}

/** A code of the API as text: "TOURIST_TRAIN" becomes "Tourist train", "CANCELLED" becomes "Cancelled". */
export function codeLabel(code: string): string {
  const words = code.toLowerCase().replaceAll('_', ' ')
  return words.charAt(0).toUpperCase() + words.slice(1)
}

/** "Tuk-tuk", "Tourist train", "Moliceiro"; a type the web UI does not know yet, e.g. E_BIKE, becomes "E bike". A trip waiting for a vehicle has no type. */
export function vehicleLabel(type: VehicleType | null): string {
  if (type === null) return 'Vehicle to be assigned'
  return VEHICLE_LABELS[type] ?? codeLabel(type)
}

const dayFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: PLATFORM_TIME_ZONE,
  weekday: 'short',
  day: 'numeric',
  month: 'short',
})
const longDayFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: PLATFORM_TIME_ZONE,
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
})
const timeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: PLATFORM_TIME_ZONE,
  hour: '2-digit',
  minute: '2-digit',
})
/** en-CA writes dates as yyyy-MM-dd, the format of the API's date filter */
const isoDayFormat = new Intl.DateTimeFormat('en-CA', { timeZone: PLATFORM_TIME_ZONE })
const priceFormat = new Intl.NumberFormat('pt-PT', { style: 'currency', currency: 'EUR' })

/** "Tue, 1 Dec" */
export function formatDay(instant: string | Date): string {
  return dayFormat.format(new Date(instant))
}

/** "Tuesday 1 December 2026" */
export function formatLongDay(instant: string | Date): string {
  return longDayFormat.format(new Date(instant))
}

/** "10:00" */
export function formatTime(instant: string | Date): string {
  return timeFormat.format(new Date(instant))
}

/** The day of an instant in Portuguese time, as yyyy-MM-dd. */
export function isoDay(instant: string | Date): string {
  return isoDayFormat.format(new Date(instant))
}

/** "45 min", "1 h", "1 h 30 min" */
export function formatDuration(minutes: number): string {
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours === 0) return `${rest} min`
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`
}

/** "15,00 €" */
export function formatPrice(euros: number): string {
  return priceFormat.format(euros)
}

/** "1 seat", "2 seats" */
export function seatsLabel(seats: number): string {
  return `${seats} ${seats === 1 ? 'seat' : 'seats'}`
}
