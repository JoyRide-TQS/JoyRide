import type { CompanyProblemReport, ProblemReport } from '../types/problemReport'
import { api } from './apiClient'

/** Query keys of the problem reports of the operator's company, for TanStack Query. */
export const problemReportKeys = {
  all: ['problem-reports'] as const,
}

/**
 * POST /api/v1/bookings/{id}/problem-reports: reports a problem with the vehicle of the tourist's completed booking
 * (SCRUM-65). The backend takes the vehicle from the booking's trip.
 */
export function reportProblem(bookingId: string, description: string): Promise<ProblemReport> {
  return api.post<ProblemReport>(`/api/v1/bookings/${encodeURIComponent(bookingId)}/problem-reports`, { description })
}

/** GET /api/v1/problem-reports: the problems reported with the vehicles of the operator's company, newest first. */
export function listProblemReports(signal?: AbortSignal): Promise<CompanyProblemReport[]> {
  return api.get<CompanyProblemReport[]>('/api/v1/problem-reports', signal)
}

/** PUT /api/v1/problem-reports/{id}/read: the logged-in operator has read it (their colleagues may not have). */
export function markProblemReportRead(id: string): Promise<void> {
  return api.put<void>(`/api/v1/problem-reports/${encodeURIComponent(id)}/read`)
}
