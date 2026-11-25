/** A problem the tourist reported with the vehicle of a booking's trip (backend: ProblemReportResponse, SCRUM-65). */
export interface ProblemReport {
  id: string
  bookingId: string
  vehicleId: string
  description: string
  /** An instant, ISO 8601 */
  createdAt: string
}
