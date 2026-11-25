import type { Revenue } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the revenue dashboard, for TanStack Query; one per company and period. */
export const revenueKeys = {
  all: ['revenue'] as const,
  forPeriod: (companyId: string, from?: string, to?: string) =>
    ['revenue', companyId, from ?? 'default', to ?? 'default'] as const,
}

/**
 * GET /api/v1/companies/{companyId}/revenue (SCRUM-72): the company's revenue from `from` to `to` (yyyy-MM-dd, both
 * included); the last 30 days when they are left out. Only the company's own operators may ask (403 otherwise).
 */
export function getRevenue(companyId: string, from?: string, to?: string, signal?: AbortSignal): Promise<Revenue> {
  const query = new URLSearchParams()
  if (from) query.set('from', from)
  if (to) query.set('to', to)
  const search = query.toString()
  return api.get<Revenue>(
    `/api/v1/companies/${encodeURIComponent(companyId)}/revenue${search ? `?${search}` : ''}`,
    signal,
  )
}
