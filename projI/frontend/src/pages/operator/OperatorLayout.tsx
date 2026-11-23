import { Outlet } from '@tanstack/react-router'

/** Wraps every operator page (hubs, vehicles, drivers; their links are in the navbar, see AREA_PAGES); the page renders in the Outlet. */
export function OperatorLayout() {
  return (
    <div>
      <Outlet />
    </div>
  )
}
