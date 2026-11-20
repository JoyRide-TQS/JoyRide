import { Link, Outlet } from '@tanstack/react-router'
import { TanStackRouterDevtools } from '@tanstack/react-router-devtools'

/** Shared layout of every page: header with navigation, then the current page. */
export function RootLayout() {
  return (
    <>
      <header>
        <nav>
          <Link to="/">JoyRide</Link> | <Link to="/tourist">Tourist</Link> |{' '}
          <Link to="/operator">Operator</Link> | <Link to="/admin">Admin</Link>
        </nav>
      </header>
      <main>
        <Outlet />
      </main>
      {/* Only shown in development; removed from the production build */}
      <TanStackRouterDevtools position="bottom-right" />
    </>
  )
}
