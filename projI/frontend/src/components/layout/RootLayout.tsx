import { Link, Outlet, useRouterState } from '@tanstack/react-router'
import { TanStackRouterDevtools } from '@tanstack/react-router-devtools'
import logo from '../../assets/JoyRide-logo.svg'
import { useAuth } from '../../hooks/useAuth'
import { NotificationsButton } from '../operator/notifications/NotificationsButton'
import { CartButton } from '../tourist/cart/CartButton'
import { TouristNotificationsButton } from '../tourist/notifications/TouristNotificationsButton'
import { Footer } from './Footer'
import type { Role } from '../../contexts/AuthContext'
import { AREA_PAGES, ROLE_AREAS } from '../../utils/roleAreas'

// Navbar buttons: rectangular, with the top-left and bottom-right corners cut on hover (clip-corners, in index.css)
const authButton = 'clip-corners px-3 py-1.5 text-sm font-medium'
// Sign up and Log out: outlined, like the secondary buttons of the landing page
const outlinedButton = `${authButton} border border-gray-300 hover:bg-gray-50`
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
  const roles = user?.roles ?? []
  // The link to an area is not needed inside that area; it stays on the other pages (home, contact, legal)
  const areaLinks = roles.filter((role) => !pathname.startsWith(ROLE_AREAS[role].to))
  // Inside an area, the navbar lists that area's pages instead
  const currentArea = roles.find((role) => pathname.startsWith(ROLE_AREAS[role].to))

  return (
    // Three columns: logo on the left, the area's pages in the middle of the window, the account on the right.
    // The two outer columns share the remaining width equally, so the middle one stays centred whatever their size.
    <header className="grid grid-cols-[1fr_auto_1fr] items-center gap-6 border-b border-gray-200 px-6 pt-4 pb-3">
      <Link to="/" className="justify-self-start">
        <img src={logo} alt="JoyRide" className="h-10 w-auto" />
      </Link>
      <div>{currentArea && <AreaNav role={currentArea} />}</div>
      {authenticated ? (
        <div className="flex items-center gap-4 justify-self-end">
          {areaLinks.map((role) => (
            <Link
              key={role}
              to={ROLE_AREAS[role].to}
              className="text-sm font-medium text-gray-700 hover:text-brand-orange-dark"
            >
              {ROLE_AREAS[role].label}
            </Link>
          ))}
          {user && <span className="text-sm text-gray-600">{user.name}</span>}
          {roles.includes('TOURIST') && <TouristNotificationsButton />}
          {roles.includes('OPERATOR') && <NotificationsButton />}
          {roles.includes('TOURIST') && <CartButton />}
          <button type="button" className={outlinedButton} onClick={() => logout()}>
            Log out
          </button>
        </div>
      ) : (
        // Both open Keycloak's own pages; Keycloak then returns to the home page, which opens the user's area.
        <div className="flex items-center gap-3 justify-self-end">
          <button type="button" className={outlinedButton} onClick={() => register('/')}>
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

/** The pages of the area the user is in (AREA_PAGES); the current one is in bold navy. */
function AreaNav({ role }: { role: Role }) {
  const pages = AREA_PAGES[role]
  if (pages.length === 0) {
    return null
  }
  return (
    <nav aria-label={ROLE_AREAS[role].label}>
      <ul className="flex items-center gap-6">
        {pages.map((page) => (
          <li key={page.label}>
            <Link
              to={page.to}
              activeOptions={{ exact: true }}
              className="block py-2 text-sm font-medium text-gray-700 hover:text-brand-orange-dark data-[status=active]:font-semibold data-[status=active]:text-brand-navy"
            >
              {page.label}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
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
