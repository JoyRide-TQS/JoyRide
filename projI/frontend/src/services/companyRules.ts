import type { CompanyRules } from '../types/operator'
import { api } from './apiClient'

/** Query key of the operator's company rules of use, for TanStack Query. */
export const companyRulesKeys = {
  all: ['company-rules'] as const,
}

/** GET /api/v1/company/rules: the rules of use of the operator's company; the defaults until it saves its own. */
export function getCompanyRules(signal?: AbortSignal): Promise<CompanyRules> {
  return api.get<CompanyRules>('/api/v1/company/rules', signal)
}

/**
 * PUT /api/v1/company/rules: saves them all (SCRUM-70). The backend answers an invalid value with a 400 per field
 * (a minimum duration above the maximum as minTripMinutesAtMostMax). They apply to new trips, bookings and assignments.
 */
export function saveCompanyRules(rules: CompanyRules): Promise<CompanyRules> {
  return api.put<CompanyRules>('/api/v1/company/rules', rules)
}
