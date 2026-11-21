import { Link, Outlet, useRouterState } from '@tanstack/react-router'
import { TanStackRouterDevtools } from '@tanstack/react-router-devtools'
import logo from '../../assets/JoyRide-logo.svg'
import { useAuth } from '../../hooks/useAuth'
import { Footer } from './Footer'
import { ROLE_AREAS } from '../../utils/roleAreas'

const outlinedButton = 'rounded-md border border-gray-300 px-3 py-1.5 text-sm font-medium hover:bg-gray-50'
// Log in and Sign up: rectangular, with the top-left and bottom-right corners cut on hover (clip-corners, in index.css)
const authButton = 'clip-corners px-3 py-1.5 text-sm font-medium'
const signUpButton = `${authButton} border border-gray-300 hover:bg-gray-50`
const logInButton = `${authButton} bg-brand-navy text-white hover:bg-brand-navy/85`

/**
 * Shared layout of every page: a header with the login state, a banner when the account cannot be used,
 * the current page in the Outlet and the footer, which stays at the bottom of the window on short pages.
 */
export function RootLayout() {
  return (
    <div className="flex min-h-screen flex-col">
      <Header />
      <AccountProblem />
      <main>
        <Outlet />
      </main>
      <Footer />
      {/* Only shown in development; removed from the production build */}
      <TanStackRouterDevtools position="bottom-right" />
    </div>
  )
}

function Header() {
  const { user, authenticated, login, register, logout } = useAuth()
  const pathname = useRouterState({ select: (state) => state.location.pathname })
  // The link to an area is not needed inside that area; it stays on the other pages (home, contact, legal)
  const areaLinks = (user?.roles ?? []).filter((role) => !pathname.startsWith(ROLE_AREAS[role].to))

  return (
    <header className="flex items-center justify-between border-b border-gray-200 px-6 pt-4 pb-3">
      <Link to="/">
        <img src={logo} alt="JoyRide" className="h-10 w-auto" />
      </Link>
      {authenticated ? (
        <div className="flex items-center gap-4">
          {areaLinks.map((role) => (
            <Link
              key={role}
              to={ROLE_AREAS[role].to}
              className="text-sm font-medium text-gray-700 hover:text-brand-orange"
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
          <button type="button" className={signUpButton} onClick={() => register('/')}>
            Sign up
          </button>
          <button type="button" className={logInButton} onClick={() => login('/')}>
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
