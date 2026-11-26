import { useQuery } from '@tanstack/react-query'
import { listProblemReports, problemReportKeys } from '../services/problemReports'
import { useAuth } from './useAuth'

/** The reports are checked again this often, so a new one shows up without reloading the page. */
const REFRESH_MS = 30_000

/**
 * The problems tourists reported with the vehicles of the operator's company (SCRUM-65), newest first, and how many
 * the logged-in operator has left to read. Not loaded for other roles.
 */
export function useProblemReports() {
  const { hasRole } = useAuth()
  const query = useQuery({
    queryKey: problemReportKeys.all,
    queryFn: ({ signal }) => listProblemReports(signal),
    enabled: hasRole('OPERATOR'),
    refetchInterval: REFRESH_MS,
  })
  const reports = query.data ?? []
  return { query, reports, unread: reports.filter((report) => !report.read).length, loaded: query.isSuccess }
}
