import type { OperatorDashboard } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the operator's dashboard, for TanStack Query; one per hub filter. */
export const operatorDashboardKeys = {
  all: ['operator-dashboard'] as const,
  forHub: (hubId?: string) => ['operator-dashboard', hubId ?? 'all-hubs'] as const,
}

/**
 * GET /api/v1/company/dashboard: the vehicles, today's and future trips and active tickets of the operator's company
 * (SCRUM-69), only of one hub when hubId is given. The web UI asks for the retired vehicles too and hides them itself,
 * so turning "Hide retired vehicles" on or off never reloads the data (AC13).
 */
export function getOperatorDashboard(hubId?: string, signal?: AbortSignal): Promise<OperatorDashboard> {
  const query = new URLSearchParams({ includeRetired: 'true' })
  if (hubId) query.set('hubId', hubId)
  return api.get<OperatorDashboard>(`/api/v1/company/dashboard?${query.toString()}`, signal)
}
