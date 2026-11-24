import { redirect } from '@tanstack/react-router'
import type { AuthState, Role } from '../contexts/AuthContext'
import { ForbiddenError } from './ForbiddenError'

/**
 * Route guard for a route's beforeLoad: only users with this role may open the route.
 * Users who are not logged in are sent to Keycloak's login page and come back to the requested page;
 * users with another role (or whose account was refused) see the 403 page (ForbiddenError, shown by RouteErrorPage),
 * which leads to their own area or to the login page with another account.
 *
 *   export const Route = createFileRoute('/operator')({
 *     beforeLoad: ({ context, location, preload }) => requireRole(context.auth, 'OPERATOR', location.href, preload),
 *   })
 *
 * While preloading (hovering a link), it never starts a login.
 * This only hides pages in the browser. The backend must still check the role on every request.
 */
export function requireRole(auth: AuthState, role: Role, requestedPath: string, preload = false): void {
  if (!auth.authenticated) {
    if (!preload) auth.login(requestedPath)
    throw redirect({ to: '/' })
  }
  if (!auth.hasRole(role)) {
    throw new ForbiddenError(role)
  }
}
