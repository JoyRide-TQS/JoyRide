import { Link, Outlet } from '@tanstack/react-router'
import { TanStackRouterDevtools } from '@tanstack/react-router-devtools'
import { useAuth } from '../../hooks/useAuth'

/** Shared layout of every page: a header with the login state, and the current page in the Outlet. */
export function RootLayout() {
  return (
    <>
      <Header />
      <main>
        <Outlet />
      </main>
      {/* Only shown in development; removed from the production build */}
      <TanStackRouterDevtools position="bottom-right" />
    </>
  )
}

function Header() {
  const { user, authenticated, logout } = useAuth()

  return (
    <header className="flex items-center justify-between border-b border-gray-200 px-6 py-3">
      <Link to="/" className="text-xl font-bold text-blue-600">
        JoyRide
      </Link>
      {authenticated ? (
        <div className="flex items-center gap-4">
          {user && <span className="text-sm text-gray-600">{user.name}</span>}
          <button
            type="button"
            className="rounded-md border border-gray-300 px-3 py-1.5 text-sm font-medium hover:bg-gray-50"
            onClick={logout}
          >
            Log out
          </button>
        </div>
      ) : (
        <Link to="/login" className="rounded-md bg-blue-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-blue-700">
          Log in
        </Link>
      )}
    </header>
  )
}
