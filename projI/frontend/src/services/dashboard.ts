import type { TouristDashboard } from '../types/dashboard'
import { api } from './apiClient'

/** Query keys of the tourist's dashboard, for TanStack Query. */
export const dashboardKeys = {
  all: ['dashboard'] as const,
}

/**
 * GET /api/v1/dashboard: the logged-in tourist's paid bookings (active and past) and their payments and refunds, with
 * the total spent (SCRUM-68).
 */
export function getDashboard(signal?: AbortSignal): Promise<TouristDashboard> {
  return api.get<TouristDashboard>('/api/v1/dashboard', signal)
}
