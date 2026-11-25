import type { Outage, SystemHealth } from '../types/systemHealth'
import { api } from './apiClient'

/** Query keys of the System Health page, for TanStack Query (SCRUM-46). */
export const systemHealthKeys = {
  status: ['admin', 'system-health'] as const,
  outages: ['admin', 'system-health', 'outages'] as const,
  history: ['admin', 'system-health', 'history'] as const,
}

/** GET /api/v1/system-health: the overall status and each component's, at the last check. */
export function getSystemHealth(signal?: AbortSignal): Promise<SystemHealth> {
  return api.get<SystemHealth>('/api/v1/system-health', signal)
}

/** GET /api/v1/system-health/outages: the latest times a component was down, newest first. */
export function listOutages(signal?: AbortSignal): Promise<Outage[]> {
  return api.get<Outage[]>('/api/v1/system-health/outages', signal)
}

/** GET /api/v1/system-health/history: the checks of the last hour, oldest first, for the response-time chart. */
export function getHistory(signal?: AbortSignal): Promise<SystemHealth[]> {
  return api.get<SystemHealth[]>('/api/v1/system-health/history', signal)
}
