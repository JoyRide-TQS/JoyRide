import type { HealthHistory, HistoryWindow, Outage, SystemHealth } from '../types/systemHealth'
import { api } from './apiClient'

/** Query keys of the System Health page, for TanStack Query (SCRUM-46). */
export const systemHealthKeys = {
  status: ['admin', 'system-health'] as const,
  outages: (window: HistoryWindow) => ['admin', 'system-health', 'outages', window] as const,
  history: (window: HistoryWindow) => ['admin', 'system-health', 'history', window] as const,
}

/** GET /api/v1/system-health: the overall status and each component's, at the last check. */
export function getSystemHealth(signal?: AbortSignal): Promise<SystemHealth> {
  return api.get<SystemHealth>('/api/v1/system-health', signal)
}

/** GET /api/v1/system-health/outages: the outages of the window (still going on or ended in it), newest first. */
export function listOutages(window: HistoryWindow, signal?: AbortSignal): Promise<Outage[]> {
  return api.get<Outage[]>(`/api/v1/system-health/outages?window=${window}`, signal)
}

/** GET /api/v1/system-health/history: the response times and statuses of the window, in 120 intervals. */
export function getHistory(window: HistoryWindow, signal?: AbortSignal): Promise<HealthHistory> {
  return api.get<HealthHistory>(`/api/v1/system-health/history?window=${window}`, signal)
}
