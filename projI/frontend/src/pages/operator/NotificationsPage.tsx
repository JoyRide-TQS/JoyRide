import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ReportCard } from '../../components/operator/notifications/ReportCard'
import { EmptyState, LoadError, LoadingBlocks, Notice, PageHeader } from '../../components/operator/PageParts'
import { errorMessage } from '../../components/operator/ui'
import { useProblemReports } from '../../hooks/useProblemReports'
import { markProblemReportRead, problemReportKeys } from '../../services/problemReports'
import type { CompanyProblemReport } from '../../types/problemReport'

/**
 * The operator's notifications (SCRUM-65): the problems tourists reported with the company's vehicles, newest first.
 * A report is left to read until the operator marks it as read or opens its vehicle, where they decide whether to open
 * a maintenance ticket.
 */
export function NotificationsPage() {
  const { query, reports, loaded } = useProblemReports()
  const queryClient = useQueryClient()

  const read = useMutation({
    mutationFn: (id: string) => markProblemReportRead(id),
    onSuccess: (_, id) => {
      queryClient.setQueryData<CompanyProblemReport[]>(problemReportKeys.all, (current) =>
        current?.map((report) => (report.id === id ? { ...report, read: true } : report)),
      )
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: problemReportKeys.all }),
  })

  return (
    <div className="mx-auto max-w-4xl px-6 py-10">
      <PageHeader eyebrow="Operator" title="Notifications" />

      {read.isError && (
        <Notice tone="error" onDismiss={() => read.reset()}>
          {errorMessage(read.error, 'Could not mark the report as read. Check your connection.')}
        </Notice>
      )}
      {query.isPending && <LoadingBlocks label="Loading notifications" />}
      {query.isError && (
        <LoadError
          title="Could not load your notifications"
          error={query.error}
          onRetry={() => void query.refetch()}
        />
      )}
      {loaded && reports.length === 0 && (
        <EmptyState title="Nothing reported" text="When a tourist reports a problem with a vehicle, it appears here." />
      )}
      {reports.length > 0 && (
        <ol className="mt-8 space-y-8" aria-busy={query.isFetching}>
          {reports.map((report) => (
            <li key={report.id}>
              <ReportCard
                report={report}
                onRead={() => read.mutate(report.id)}
                pending={read.isPending && read.variables === report.id}
              />
            </li>
          ))}
        </ol>
      )}
    </div>
  )
}
