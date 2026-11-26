import { useQuery } from '@tanstack/react-query'
import { useId, useState } from 'react'
import { BookingItemCard } from '../../components/tourist/dashboard/BookingItemCard'
import { type BookingTab, BookingTabs } from '../../components/tourist/dashboard/BookingTabs'
import { CancelBookingDialog } from '../../components/tourist/dashboard/CancelBookingDialog'
import { ChargeHistory } from '../../components/tourist/dashboard/ChargeHistory'
import { EmptyBookings } from '../../components/tourist/dashboard/EmptyBookings'
import { ReportProblemDialog } from '../../components/tourist/dashboard/ReportProblemDialog'
import { SpendingSummary } from '../../components/tourist/dashboard/SpendingSummary'
import { useDashboardCancel } from '../../components/tourist/dashboard/useDashboardCancel'
import { useReportProblem } from '../../components/tourist/dashboard/useReportProblem'
import { Toast } from '../../components/tourist/Toast'
import { apiErrorMessage } from '../../services/ApiError'
import { dashboardKeys, getDashboard } from '../../services/dashboard'
import { toBookingItems } from '../../utils/dashboard'

/**
 * The tourist's dashboard (SCRUM-68): their paid bookings, the trips still ahead ("active") or taken ("past"), and the
 * history of their payments and refunds with the total spent. Active trips can be cancelled from here (refunded by
 * BR16); a cancelled trip leaves the list and its refund joins the history. Unpaid bookings stay in the cart.
 * A problem with the vehicle of a past trip can be reported (SCRUM-65).
 */
export function MyBookingsPage() {
  const dashboard = useQuery({
    queryKey: dashboardKeys.all,
    queryFn: ({ signal }) => getDashboard(signal),
    // A trip ends, or a refund goes through, while the page is open: check again now and then
    refetchInterval: 60_000,
  })
  const [tab, setTab] = useState<BookingTab>('active')
  const cancel = useDashboardCancel()
  const report = useReportProblem()
  const panelId = useId()

  const data = dashboard.data
  const items = data ? toBookingItems(data.bookings[tab], data.bookings.itineraries) : []

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">My bookings</h1>

      {dashboard.isError ? (
        <DashboardError
          message={apiErrorMessage(dashboard.error, 'Something went wrong. Check your connection.')}
          onRetry={() => void dashboard.refetch()}
        />
      ) : (
        <div className="mt-8 grid gap-8 lg:grid-cols-12 lg:items-start lg:gap-12">
          <section aria-label="Your bookings" className="lg:col-span-7 xl:col-span-8">
            <BookingTabs
              selected={tab}
              counts={{ past: data?.bookings.past.length ?? null, active: data?.bookings.active.length ?? null }}
              onSelect={setTab}
              panelId={panelId}
            />
            <div
              id={panelId}
              role="tabpanel"
              aria-labelledby={`${panelId}-${tab}`}
              aria-busy={dashboard.isFetching}
              className="mt-6"
            >
              {dashboard.isPending && <LoadingList />}
              {data && items.length === 0 && <EmptyBookings tab={tab} />}
              {items.length > 0 && (
                <ul className="space-y-4">
                  {items.map((item) => (
                    <li key={item.key}>
                      <BookingItemCard
                        item={item}
                        onCancel={cancel.ask}
                        cancelling={cancel.cancelling}
                        onReport={report.open}
                      />
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </section>

          <aside aria-label="Payments and charges" className="space-y-6 lg:sticky lg:top-8 lg:col-span-5 xl:col-span-4">
            {data ? (
              <>
                <SpendingSummary charges={data.charges} />
                <ChargeHistory entries={data.charges.entries} />
              </>
            ) : (
              <div aria-label="Loading your payments" className="space-y-6 motion-safe:animate-pulse">
                <div className="h-40 bg-gray-200" />
                <div className="h-72 bg-gray-200" />
              </div>
            )}
          </aside>
        </div>
      )}

      <CancelBookingDialog
        cancellation={cancel.asking}
        cancelling={cancel.cancelling}
        onConfirm={cancel.confirm}
        onClose={cancel.dismiss}
      />
      <ReportProblemDialog booking={report.reporting} onClose={report.close} onReported={report.reported} />
      {cancel.toast && <Toast key={cancel.toast.id} message={cancel.toast.message} onClose={cancel.closeToast} />}
      {report.toast && <Toast key={report.toast.id} message={report.toast.message} onClose={report.closeToast} />}
    </div>
  )
}

function LoadingList() {
  return (
    <div aria-label="Loading your bookings" className="space-y-4 motion-safe:animate-pulse">
      <div className="h-36 bg-gray-200" />
      <div className="h-36 bg-gray-200" />
    </div>
  )
}

function DashboardError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div role="alert" className="mt-8 border border-red-300 bg-red-50 px-6 py-5 text-red-800">
      <p className="font-semibold">Could not load your bookings</p>
      <p className="mt-1 text-sm">{message}</p>
      <button
        type="button"
        onClick={onRetry}
        className="clip-corners mt-4 bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85"
      >
        Try again
      </button>
    </div>
  )
}
