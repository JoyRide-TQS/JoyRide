import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { ActiveTickets } from '../../components/operator/dashboard/ActiveTickets'
import { VehicleList } from '../../components/operator/dashboard/FleetOverview'
import { TripsTable } from '../../components/operator/dashboard/TripsTable'
import { LoadError, LoadingBlocks, PageHeader } from '../../components/operator/PageParts'
import { secondaryButton } from '../../components/operator/ui'
import { hubKeys, listHubs } from '../../services/hubs'
import { getOperatorDashboard, operatorDashboardKeys } from '../../services/operatorDashboard'
import { formatTime } from '../../utils/tripFormat'

const route = getRouteApi('/operator/dashboard')

/**
 * The operator's dashboard (SCRUM-69): the company's vehicles and their count per state, today's trips, the future
 * scheduled ones and the active maintenance tickets, optionally of one hub (AC12, ?hubId= in the URL).
 * <p>
 * AC13: the data is loaded when the page opens and stays as it was until the operator presses "Refresh" (or reloads
 * the page): it is never reloaded on its own, not when the window regains focus nor when another page changes a
 * vehicle, trip or ticket. Hiding retired vehicles filters what was loaded.
 */
export function OperatorDashboardPage() {
  const { hubId } = route.useSearch()
  const navigate = route.useNavigate()
  const [hideRetired, setHideRetired] = useState(true)

  const hubs = useQuery({ queryKey: hubKeys.all, queryFn: ({ signal }) => listHubs(signal) })
  const dashboard = useQuery({
    queryKey: operatorDashboardKeys.forHub(hubId),
    queryFn: ({ signal }) => getOperatorDashboard(hubId, signal),
    staleTime: Infinity,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    // Opening the page again shows the data as it is then
    refetchOnMount: 'always',
  })

  const hubOptions = hubs.data ?? []
  const loadedAt = dashboard.dataUpdatedAt ? formatTime(new Date(dashboard.dataUpdatedAt)) : null

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <PageHeader eyebrow="Operator" title="Dashboard">
        <div className="flex flex-wrap items-end gap-3">
          {hubOptions.length > 1 && (
            <label className="flex flex-col text-sm font-medium text-brand-navy">
              Hub
              <select
                value={hubId ?? ''}
                onChange={(event) =>
                  void navigate({ search: event.target.value ? { hubId: event.target.value } : {} })
                }
                className="mt-1 border border-gray-300 bg-white px-3 py-2 text-sm"
              >
                <option value="">All hubs</option>
                {hubOptions.map((hub) => (
                  <option key={hub.id} value={hub.id}>
                    {hub.name}
                  </option>
                ))}
              </select>
            </label>
          )}
          <button
            type="button"
            onClick={() => void dashboard.refetch()}
            disabled={dashboard.isFetching}
            className={secondaryButton}
          >
            {dashboard.isFetching ? 'Refreshing…' : 'Refresh'}
          </button>
        </div>
      </PageHeader>
      <p className="mt-3 max-w-3xl text-gray-600">
        Your company's vehicles, trips and maintenance tickets. Times are in Lisbon time (GMT in winter, WEST in
        summer).
        {loadedAt && <> Data as of {loadedAt}; press Refresh to see changes since then.</>}
      </p>

      <div aria-busy={dashboard.isFetching}>
        {dashboard.isPending && <LoadingBlocks label="Loading the dashboard" count={6} />}
        {dashboard.isError && (
          <LoadError
            title="Could not load the dashboard"
            error={dashboard.error}
            onRetry={() => void dashboard.refetch()}
          />
        )}
        {dashboard.data && (
          <>
            <VehicleList
              vehicles={dashboard.data.vehicles}
              counts={dashboard.data.vehicleCounts}
              hideRetired={hideRetired}
              onHideRetiredChange={setHideRetired}
            />
            <TripsTable
              title="Today's trips"
              trips={dashboard.data.todayTrips}
              withDate={false}
              empty="No trips to display today."
            />
            <TripsTable
              title="Future trips"
              trips={dashboard.data.futureTrips}
              withDate
              empty="No future trips to display."
            />
            <ActiveTickets tickets={dashboard.data.tickets} />
          </>
        )}
      </div>
    </div>
  )
}
