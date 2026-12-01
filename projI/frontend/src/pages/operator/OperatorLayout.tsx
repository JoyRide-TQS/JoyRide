import { Outlet } from '@tanstack/react-router'

/** Wraps every operator page (dashboard, trips, hubs, vehicles, drivers, maintenance; their links are in the navbar, see AREA_PAGES); the page renders in the Outlet. */
export function OperatorLayout() {
  return (
    <div>
      <Outlet />
    </div>
  )
}
