import { Link, Outlet } from '@tanstack/react-router'
import { TanStackRouterDevtools } from '@tanstack/react-router-devtools'
import logo from '../../assets/JoyRide-logo.svg'
import { useAuth } from '../../hooks/useAuth'
import { ROLE_AREAS } from '../../utils/roleAreas'

const outlinedButton = 'rounded-md border border-gray-300 px-3 py-1.5 text-sm font-medium hover:bg-gray-50'
const primaryButton = 'rounded-md bg-blue-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-blue-700'

/**
 * Shared layout of every page: a header with the login state, a banner when the account cannot be used,
 * and the current page in the Outlet.
 */
export function RootLayout() {
  return (
    <>
      <Header />
      <AccountProblem />
      <main>
        <Outlet />
      </main>
      {/* Only shown in development; removed from the production build */}
      <TanStackRouterDevtools position="bottom-right" />
    </>
  )
}

function Header() {
  const { user, authenticated, login, register, logout } = useAuth()

  return (
    <header className="flex items-center justify-between border-b border-gray-200 px-6 pt-4 pb-3">
      <Link to="/">
        <img src={logo} alt="JoyRide" className="h-10 w-auto" />
      </Link>
      {authenticated ? (
        <div className="flex items-center gap-4">
          {user?.roles.map((role) => (
            <Link
              key={role}
              to={ROLE_AREAS[role].to}
              className="text-sm font-medium text-gray-700 hover:text-blue-600"
              activeProps={{ className: 'text-blue-600' }}
            >
              {ROLE_AREAS[role].label}
            </Link>
          ))}
          {user && <span className="text-sm text-gray-600">{user.name}</span>}
          <button type="button" className={outlinedButton} onClick={logout}>
            Log out
          </button>
        </div>
      ) : (
        // Both open Keycloak's own pages; Keycloak then returns to the home page, which opens the user's area.
        <div className="flex items-center gap-3">
          <button type="button" className={outlinedButton} onClick={() => register('/')}>
            Sign up
          </button>
          <button type="button" className={primaryButton} onClick={() => login('/')}>
            Log in
          </button>
        </div>
      )}
    </header>
  )
}

/**
 * Logged in to Keycloak, but JoyRide cannot open the account: it was refused (e.g. a tourist under 18, BR1),
 * the API could not be reached, or the account has no JoyRide role yet.
 */
function AccountProblem() {
  const { user, authenticated, error } = useAuth()

  if (!authenticated || (user && user.roles.length > 0 && !error)) {
    return null
  }
  return (
    <p role="alert" className="border-b border-red-300 bg-red-50 px-6 py-3 text-sm text-red-800">
      {error ?? 'Your account has no access to JoyRide.'}
    </p>
  )
}
