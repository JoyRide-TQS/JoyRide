import type { MaintenanceOutcome, MaintenancePriority, MaintenanceTicketState, VehicleState } from '../types/operator'
import { formatDay, formatTime } from './tripFormat'

/** The priorities in the order the form offers them, with their SLA (BR29, as in the backend's MaintenanceSla). */
export const PRIORITIES: { value: MaintenancePriority; label: string; sla: string }[] = [
  { value: 'HIGH', label: 'High', sla: 'within 4 hours' },
  { value: 'MEDIUM', label: 'Medium', sla: 'within 24 hours' },
  { value: 'LOW', label: 'Low', sla: 'within 3 days' },
]

export const PRIORITY_LABELS: Record<MaintenancePriority, string> = {
  HIGH: 'High',
  MEDIUM: 'Medium',
  LOW: 'Low',
}

export const PRIORITY_BADGES: Record<MaintenancePriority, string> = {
  HIGH: 'bg-red-100 text-red-800',
  MEDIUM: 'bg-brand-yellow/40 text-brand-navy',
  LOW: 'bg-gray-200 text-gray-700',
}

/** The states the tickets page filters by; "Open" (no state) shows OPEN, ASSIGNED and IN_PROGRESS together. */
export const TICKET_STATES: MaintenanceTicketState[] = ['OPEN', 'ASSIGNED', 'IN_PROGRESS', 'CLOSED', 'CANCELLED']

export const TICKET_STATE_LABELS: Record<MaintenanceTicketState, string> = {
  OPEN: 'Open',
  ASSIGNED: 'Assigned',
  IN_PROGRESS: 'In progress',
  CLOSED: 'Closed',
  CANCELLED: 'Cancelled',
}

/** A vehicle in these states can get a ticket (SCRUM-66); the backend checks it again. */
export const TICKET_VEHICLE_STATES: VehicleState[] = ['AVAILABLE', 'RESERVED', 'UNDER_MAINTENANCE']

/** "Tue, 1 Dec, 14:00", in Lisbon time. */
export function formatDeadline(instant: string): string {
  return `${formatDay(instant)}, ${formatTime(instant)}`
}

export const OUTCOME_LABELS: Record<MaintenanceOutcome, string> = {
  REPAIRED: 'Repaired',
  NOT_REPAIRABLE: 'Not repairable',
}

/** A ticket is open until it is closed or cancelled (SCRUM-67). */
export function isOpenTicket(state: MaintenanceTicketState): boolean {
  return state !== 'CLOSED' && state !== 'CANCELLED'
}
