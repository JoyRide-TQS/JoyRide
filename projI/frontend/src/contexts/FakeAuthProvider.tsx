import type { ReactNode } from 'react'
import { AuthContext, type AuthState } from './AuthContext'

/*
 * TEMPORARY, until Keycloak is set up: everyone is the same synthetic user with every role,
 * so all pages open by typing their URL (/tourist, /operator, /admin). No passwords, no tokens.
 * Replace this provider with a Keycloak one that implements the same AuthState; the route guards
 * (requireRole) then start restricting each area to its role.
 */
const DEV_AUTH: AuthState = {
  user: {
    id: 'dev-user',
    name: 'Dev User',
    email: 'dev@example.test',
    roles: ['TOURIST', 'OPERATOR', 'ADMIN'],
  },
  hasRole: () => true,
}

export function FakeAuthProvider({ children }: { children: ReactNode }) {
  return <AuthContext.Provider value={DEV_AUTH}>{children}</AuthContext.Provider>
}
