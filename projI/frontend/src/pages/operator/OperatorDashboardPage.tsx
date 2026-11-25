import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { ActiveTickets } from '../../components/operator/dashboard/ActiveTickets'
import { AtAGlance } from '../../components/operator/dashboard/AtAGlance'
import { VehicleList } from '../../components/operator/dashboard/FleetOverview'
import { TripsTable } from '../../components/operator/dashboard/TripsTable'
import { LoadError, LoadingBlocks } from '../../components/operator/PageParts'
import { RefreshIcon } from '../../components/operator/dashboard/icons'
import { secondaryButton } from '../../components/operator/ui'
import { PinIcon } from '../../components/tourist/icons'
import { hubKeys, listHubs } from '../../services/hubs'
import { getOperatorDashboard, operatorDashboardKeys } from '../../services/operatorDashboard'
import { greeting } from '../../utils/relativeTime'
import { formatLongDay, formatTime } from '../../utils/tripFormat'

const route = getRouteApi('/operator/dashboard')

/**
 * The operator's dashboard (SCRUM-69), read from top to bottom like a morning briefing: what needs attention ("At a
 * glance"), today's trips, the open maintenance tickets, the upcoming trips and the fleet; optionally of one hub
 * (AC12, ?hubId= in the URL).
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

  const now = new Date()
  const hubOptions = hubs.data ?? []

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="font-semibold text-brand-orange">{formatLongDay(now)}</p>
          <h1 className="mt-1 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">
            {greeting(now)}
          </h1>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          {hubOptions.length > 1 && (
            <label className="flex items-center gap-2 border border-gray-300 bg-white px-3 py-2 text-sm text-brand-navy">
              <PinIcon className="h-4 w-4" />
              <span className="sr-only">Hub</span>
              <select
                value={hubId ?? ''}
                onChange={(event) =>
                  void navigate({ search: event.target.value ? { hubId: event.target.value } : {} })
                }
                className="bg-transparent"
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
            title="Refresh (times in Lisbon time, GMT/WEST)"
            className={`${secondaryButton} inline-flex items-center gap-2`}
          >
            <RefreshIcon className={`h-4 w-4 ${dashboard.isFetching ? 'motion-safe:animate-spin' : ''}`} />
            <span className="sr-only">Refresh, last updated at</span>
            {dashboard.dataUpdatedAt > 0 ? formatTime(new Date(dashboard.dataUpdatedAt)) : '…'}
          </button>
        </div>
      </header>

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
            <AtAGlance dashboard={dashboard.data} />
            <TripsTable
              id="todays-trips"
              title="Today"
              trips={dashboard.data.todayTrips}
              groupByDay={false}
              empty="No trips today"
              now={now}
            />
            <ActiveTickets tickets={dashboard.data.tickets} now={now} />
            <TripsTable
              id="future-trips"
              title="Upcoming"
              trips={dashboard.data.futureTrips}
              groupByDay
              empty="No upcoming trips"
              now={now}
            />
            <VehicleList
              vehicles={dashboard.data.vehicles}
              counts={dashboard.data.vehicleCounts}
              hideRetired={hideRetired}
              onHideRetiredChange={setHideRetired}
              now={now}
            />
          </>
        )}
      </div>
    </div>
  )
}
