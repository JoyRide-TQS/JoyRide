import { redirect } from '@tanstack/react-router'
import type { AuthState, Role } from '../contexts/AuthContext'

/**
 * Route guard for a route's beforeLoad: only users with this role may open the route.
 * Users who are not logged in go to the login page; users with other roles go to the home page.
 *
 *   export const Route = createFileRoute('/operator')({
 *     beforeLoad: ({ context }) => requireRole(context.auth, 'OPERATOR'),
 *   })
 *
 * This only hides pages in the browser. The backend must still check the role on every request.
 */
export function requireRole(auth: AuthState, role: Role): void {
  if (!auth.user) {
    throw redirect({ to: '/login' })
  }
  if (!auth.hasRole(role)) {
    throw redirect({ to: '/' })
  }
}
