import { Outlet } from '@tanstack/react-router'
import { TanStackRouterDevtools } from '@tanstack/react-router-devtools'

/** Shared layout of every page: the current page renders in the Outlet. */
export function RootLayout() {
  return (
    <>
      <main>
        <Outlet />
      </main>
      {/* Only shown in development; removed from the production build */}
      <TanStackRouterDevtools position="bottom-right" />
    </>
  )
}
