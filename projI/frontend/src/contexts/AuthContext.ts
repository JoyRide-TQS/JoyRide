import { createContext } from 'react'

/** The roles of the platform; they match the Keycloak realm roles. */
export type Role = 'TOURIST' | 'OPERATOR' | 'ADMIN'

export interface CurrentUser {
  id: string
  name: string
  email: string
  roles: Role[]
}

/**
 * What the rest of the app knows about the logged-in user. Pages, route guards and the API client
 * only use this interface, so replacing the temporary login with Keycloak only changes the provider.
 */
export interface AuthState {
  user: CurrentUser | null
  hasRole: (role: Role) => boolean
}

export const AuthContext = createContext<AuthState | null>(null)
