import Keycloak from 'keycloak-js'

/**
 * The Keycloak client of the web UI (realm joyride, public client joyride-frontend, authorization code + PKCE).
 * The values come from VITE_KEYCLOAK_* (see .env.example); they default to the local Docker Compose stack.
 */
export const keycloak = new Keycloak({
  url: import.meta.env.VITE_KEYCLOAK_URL || 'http://localhost:8180',
  realm: import.meta.env.VITE_KEYCLOAK_REALM || 'joyride',
  clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID || 'joyride-frontend',
})

let initialization: Promise<boolean> | undefined

/** Paths of the app that only open Keycloak's login or sign-up page */
const OPENS_KEYCLOAK = ['/login', '/signup']

/**
 * Starts the Keycloak client once (React StrictMode mounts twice in development). With check-sso,
 * a user who already has a Keycloak session is logged in silently; nobody is forced to log in.
 */
export function initKeycloak(): Promise<boolean> {
  initialization ??= keycloak.init({
    // /login and /signup only open Keycloak's page (routes/login.tsx), so they skip the session check: the check
    // goes to Keycloak and back, which adds a history entry that the back button would return to, opening Keycloak
    // again. A user who already has a session is logged in by Keycloak itself and sent back.
    onLoad: OPENS_KEYCLOAK.includes(window.location.pathname) ? undefined : 'check-sso',
    pkceMethod: 'S256',
    checkLoginIframe: false,
  })
  return initialization
}

/** A valid access token, refreshed when it expires in less than 30 s; undefined when logged out. */
export async function freshAccessToken(): Promise<string | undefined> {
  if (!keycloak.authenticated) {
    return undefined
  }
  try {
    await keycloak.updateToken(30)
  } catch {
    keycloak.clearToken()
    return undefined
  }
  return keycloak.token
}
