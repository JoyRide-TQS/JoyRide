import { Outlet } from '@tanstack/react-router'

/** Wraps every operator page (e.g. a operator sub-menu); the current operator page renders in the Outlet. */
export function OperatorLayout() {
  return (
    <div>
      <Outlet />
    </div>
  )
}
