import type {
  MaintenanceOutcome,
  MaintenanceTicket,
  MaintenanceTicketInput,
  MaintenanceTicketState,
} from '../types/operator'
import { api } from './apiClient'

/** Query keys of the company's maintenance tickets, for TanStack Query. */
export const maintenanceTicketKeys = {
  all: ['maintenance-tickets'] as const,
  list: (state?: MaintenanceTicketState) => ['maintenance-tickets', state ?? 'open'] as const,
}

/**
 * GET /api/v1/maintenance-tickets: the tickets of the operator's company, the earliest SLA deadline first (SCRUM-66).
 * Without a state, the open ones (OPEN, ASSIGNED and IN_PROGRESS).
 */
export function listMaintenanceTickets(state?: MaintenanceTicketState, signal?: AbortSignal): Promise<MaintenanceTicket[]> {
  const query = state ? `?state=${encodeURIComponent(state)}` : ''
  return api.get<MaintenanceTicket[]>(`/api/v1/maintenance-tickets${query}`, signal)
}

/**
 * POST /api/v1/maintenance-tickets: opens a ticket; the vehicle goes into maintenance and leaves its scheduled trips
 * (SCRUM-66). The backend answers missing fields with a 400 per field, and a vehicle in use, inactive or retired with
 * a 422 and the reason.
 */
export function openMaintenanceTicket(ticket: MaintenanceTicketInput): Promise<MaintenanceTicket> {
  return api.post<MaintenanceTicket>('/api/v1/maintenance-tickets', ticket)
}

/**
 * PUT /api/v1/maintenance-tickets/{id}/state: moves a ticket through its lifecycle (SCRUM-67): ASSIGNED, back to OPEN,
 * IN_PROGRESS, CLOSED (with an outcome) or CANCELLED. The backend answers a change the lifecycle does not allow with a
 * 422 and the reason. Closing or cancelling the vehicle's last open ticket takes it out of maintenance.
 */
export function changeMaintenanceTicketState(
  id: string,
  state: MaintenanceTicketState,
  outcome?: MaintenanceOutcome,
): Promise<MaintenanceTicket> {
  return api.put<MaintenanceTicket>(`/api/v1/maintenance-tickets/${encodeURIComponent(id)}/state`, { state, outcome })
}
