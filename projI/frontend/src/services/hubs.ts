import type { Hub, HubInput } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the operator's hubs, for TanStack Query. */
export const hubKeys = {
  all: ['hubs'] as const,
}

/** GET /api/v1/hubs: the hubs of the operator's company, sorted by name (SCRUM-50). */
export function listHubs(signal?: AbortSignal): Promise<Hub[]> {
  return api.get<Hub[]>('/api/v1/hubs', signal)
}

/** POST /api/v1/hubs: registers a hub in the operator's company. */
export function createHub(hub: HubInput): Promise<Hub> {
  return api.post<Hub>('/api/v1/hubs', hub)
}

/** PUT /api/v1/hubs/{id}: edits a hub of the operator's company. */
export function updateHub(id: string, hub: HubInput): Promise<Hub> {
  return api.put<Hub>(`/api/v1/hubs/${encodeURIComponent(id)}`, hub)
}
