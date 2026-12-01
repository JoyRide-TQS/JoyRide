import { createContext } from 'react'

/** The roles of the platform; they match the Keycloak realm roles. */
export type Role = 'TOURIST' | 'OPERATOR' | 'ADMIN'

/** The logged-in user, as returned by GET /api/v1/users/me. */
export interface CurrentUser {
  id: string
  name: string
  email: string
  roles: Role[]
  /** The operator's company (e.g. for its revenue page, SCRUM-72); null for other users and for an operator without one */
  companyId: string | null
}

/**
 * What the rest of the app knows about the logged-in user. Pages, route guards and the API client
 * only use this interface, so the login provider can change without touching them.
 */
export interface AuthState {
  /** The JoyRide account, or null when nobody is logged in (or the account was refused). */
  user: CurrentUser | null
  /** Logged in to Keycloak, even if JoyRide refused the account (see error). */
  authenticated: boolean
  /** Why JoyRide refused the account, e.g. a tourist under 18 (BR1). */
  error: string | null
  hasRole: (role: Role) => boolean
  /** Opens Keycloak's login page; comes back to redirectPath (default: the current page). */
  login: (redirectPath?: string, options?: AuthPageOptions) => void
  /** Opens Keycloak's sign-up page. */
  register: (redirectPath?: string, options?: AuthPageOptions) => void
  /** Logs out of Keycloak; comes back to redirectPath (default: the home page), e.g. /login to switch account. */
  logout: (redirectPath?: string) => void
}

export interface AuthPageOptions {
  /**
   * Replace the current page in the browser history, e.g. for /login, which only opens Keycloak: otherwise the
   * browser's back button would return to it and it would open Keycloak again.
   */
  replace?: boolean
}

export const AuthContext = createContext<AuthState | null>(null)
