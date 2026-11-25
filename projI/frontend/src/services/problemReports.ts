import type { ProblemReport } from '../types/problemReport'
import { api } from './apiClient'

/**
 * POST /api/v1/bookings/{id}/problem-reports: reports a problem with the vehicle of the tourist's completed booking
 * (SCRUM-65). The backend takes the vehicle from the booking's trip.
 */
export function reportProblem(bookingId: string, description: string): Promise<ProblemReport> {
  return api.post<ProblemReport>(`/api/v1/bookings/${encodeURIComponent(bookingId)}/problem-reports`, { description })
}
