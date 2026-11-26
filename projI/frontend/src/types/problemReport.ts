/** A problem the tourist reported with the vehicle of a booking's trip (backend: ProblemReportResponse, SCRUM-65). */
export interface ProblemReport {
  id: string
  bookingId: string
  vehicleId: string
  description: string
  /** An instant, ISO 8601 */
  createdAt: string
}

/**
 * A problem a tourist reported with a vehicle of the operator's company (backend: CompanyProblemReportResponse,
 * SCRUM-65); nothing says who the tourist is.
 */
export interface CompanyProblemReport {
  id: string
  vehicleId: string
  vehicleCode: string
  bookingCode: string | null
  tripId: string
  tripTitle: string
  description: string
  /** An instant, ISO 8601 */
  createdAt: string
  /** Whether the logged-in operator has read it */
  read: boolean
}
