import type { FaultSeverity } from '../types/operator'

/** The names of the fleet simulator's fault codes (SCRUM-264); another code is shown from its own words. */
const FAULT_NAMES: Record<string, string> = {
  BRAKE_WEAR: 'Brake wear',
  FLAT_TIRE: 'Flat tyre',
  BATTERY_OVERHEAT: 'Battery overheat',
}

/** "Flat tyre" for FLAT_TIRE; "Door jammed" for an unknown DOOR_JAMMED. */
export function faultName(code: string): string {
  const known = FAULT_NAMES[code]
  if (known) return known
  const words = code.toLowerCase().split('_').filter(Boolean).join(' ')
  return words.charAt(0).toUpperCase() + words.slice(1)
}

/** Badge colours by severity (DESIGN.md, "Vehicle fault"); an unknown severity looks like a warning. */
export function faultBadge(severity: FaultSeverity | null): string {
  switch (severity) {
    case 'CRITICAL':
      return 'border border-red-300 bg-red-50 text-red-800'
    case 'INFO':
      return 'border border-gray-300 bg-gray-50 text-gray-700'
    default:
      return 'border border-brand-orange text-brand-navy'
  }
}
