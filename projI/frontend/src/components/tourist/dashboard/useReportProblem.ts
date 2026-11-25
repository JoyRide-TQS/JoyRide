import { useState } from 'react'
import { useToast } from '../../../hooks/useToast'
import type { DashboardBooking } from '../../../types/dashboard'

/**
 * Reporting a problem from the dashboard (SCRUM-65): "Report a problem" opens the dialog for that booking
 * (`reporting`); once it is sent the dialog closes and `toast` says so. A booking can be reported again.
 */
export function useReportProblem() {
  const [reporting, setReporting] = useState<DashboardBooking | null>(null)
  const { toast, say, closeToast } = useToast()

  function reported(booking: DashboardBooking) {
    // The tourist may have closed this dialog, and opened another, while the report was being sent
    setReporting((current) => (current?.id === booking.id ? null : current))
    say(`Problem reported. ${booking.trip.companyName} can now see it.`)
  }

  return { reporting, open: setReporting, close: () => setReporting(null), reported, toast, closeToast }
}
