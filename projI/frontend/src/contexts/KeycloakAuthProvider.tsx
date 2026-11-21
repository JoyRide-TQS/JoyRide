import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, setAccessTokenProvider } from '../services/apiClient'
import { ApiError } from '../services/ApiError'
import { freshAccessToken, initKeycloak, keycloak } from '../services/keycloak'
import { AuthContext, type AuthState, type CurrentUser, type Role } from './AuthContext'

/** Body of GET /api/v1/users/me. */
interface CurrentUserResponse {
  id: string
  email: string | null
  firstName: string | null
  lastName: string | null
  roles: Role[]
}

function toCurrentUser(response: CurrentUserResponse): CurrentUser {
  const name = [response.firstName, response.lastName].filter(Boolean).join(' ')
  return { id: response.id, name: name || (response.email ?? ''), email: response.email ?? '', roles: response.roles }
}

function urlOf(redirectPath?: string): string {
  return redirectPath ? new URL(redirectPath, window.location.origin).href : window.location.href
}

/**
 * Logs users in with Keycloak (sign-up and login happen on Keycloak's pages), sends the access token on every
 * API call and loads the JoyRide account from GET /api/v1/users/me, whose roles decide which area opens.
 */
export function KeycloakAuthProvider({ children }: { children: ReactNode }) {
  const [ready, setReady] = useState(false)
  const [authenticated, setAuthenticated] = useState(false)
  const [user, setUser] = useState<CurrentUser | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setAccessTokenProvider(freshAccessToken)
    let active = true
    initKeycloak()
      .then(async (loggedIn) => {
        if (!active || !loggedIn) {
          return
        }
        setAuthenticated(true)
        try {
          setUser(toCurrentUser(await api.get<CurrentUserResponse>('/api/v1/users/me')))
        } catch (e) {
          setError(e instanceof ApiError ? (e.detail ?? e.title) : 'Could not load your account.')
        }
      })
      .catch(() => active && setError('Could not reach the login server (Keycloak).'))
      .finally(() => active && setReady(true))
    return () => {
      active = false
    }
  }, [])

  const hasRole = useCallback((role: Role) => user?.roles.includes(role) ?? false, [user])
  const login = useCallback((redirectPath?: string) => {
    void keycloak.login({ redirectUri: urlOf(redirectPath) })
  }, [])
  const register = useCallback((redirectPath?: string) => {
    void keycloak.register({ redirectUri: urlOf(redirectPath) })
  }, [])
  const logout = useCallback(() => {
    void keycloak.logout({ redirectUri: window.location.origin + '/login' })
  }, [])

  const value = useMemo<AuthState>(
    () => ({ user, authenticated, error, hasRole, login, register, logout }),
    [user, authenticated, error, hasRole, login, register, logout],
  )

  if (!ready) {
    return <p className="p-8 text-gray-600">Loading…</p>
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
