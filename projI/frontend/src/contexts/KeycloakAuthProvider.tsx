import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, setAccessTokenProvider } from '../services/apiClient'
import { ApiError } from '../services/ApiError'
import { freshAccessToken, initKeycloak, keycloak } from '../services/keycloak'
import { leaveForAuth, withHomeHint } from '../utils/authTransition'
import { AuthContext, type AuthPageOptions, type AuthState, type CurrentUser, type Role } from './AuthContext'

/** Body of GET /api/v1/users/me. */
interface CurrentUserResponse {
  id: string
  email: string | null
  firstName: string | null
  lastName: string | null
  roles: Role[]
  companyId?: string | null
}

function toCurrentUser(response: CurrentUserResponse): CurrentUser {
  const name = [response.firstName, response.lastName].filter(Boolean).join(' ')
  return { id: response.id, name: name || (response.email ?? ''), email: response.email ?? '', roles: response.roles, companyId: response.companyId ?? null }
}

function urlOf(redirectPath?: string): string {
  return redirectPath ? new URL(redirectPath, window.location.origin).href : window.location.href
}

/**
 * Opens a Keycloak page (keycloak.login() and register() do the same with location.assign), after the home page's
 * animation (leaveForAuth). Can replace the current page in the history (options.replace).
 */
function openKeycloakPage(createUrl: () => Promise<string>, options?: AuthPageOptions) {
  leaveForAuth((fromHome) => {
    void createUrl().then((url) => {
      const target = fromHome ? withHomeHint(url) : url
      if (options?.replace) {
        window.location.replace(target)
      } else {
        window.location.assign(target)
      }
    })
  })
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
  // On the home page, the landing content first moves to the left half of the screen (authTransition.ts)
  const login = useCallback((redirectPath?: string, options?: AuthPageOptions) => {
    openKeycloakPage(() => keycloak.createLoginUrl({ redirectUri: urlOf(redirectPath) }), options)
  }, [])
  const register = useCallback((redirectPath?: string, options?: AuthPageOptions) => {
    openKeycloakPage(() => keycloak.createRegisterUrl({ redirectUri: urlOf(redirectPath) }), options)
  }, [])
  const logout = useCallback((redirectPath = '/') => {
    void keycloak.logout({ redirectUri: window.location.origin + redirectPath })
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
