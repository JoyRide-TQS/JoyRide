import { Outlet } from '@tanstack/react-router'

/** Wraps every tourist page (e.g. a tourist sub-menu); the current tourist page renders in the Outlet. */
export function TouristLayout() {
  return (
    <div>
      <Outlet />
    </div>
  )
}
