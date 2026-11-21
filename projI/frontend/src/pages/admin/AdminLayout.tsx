import { Outlet } from '@tanstack/react-router'

/** Wraps every admin page (e.g. a admin sub-menu); the current admin page renders in the Outlet. */
export function AdminLayout() {
  return (
    <div>
      <Outlet />
    </div>
  )
}
