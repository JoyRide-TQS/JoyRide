import { redirect } from '@tanstack/react-router'
import type { AuthState } from '../contexts/AuthContext'

/**
 * beforeLoad of /login and /signup: short addresses of the app that open Keycloak's login or sign-up page, so they
 * can be shared or typed. Keycloak's own address cannot be short: every request carries new security values
 * (state, nonce, PKCE), so the address bar shows it while the user is on Keycloak's page.
 * After logging in, Keycloak returns to the home page, which opens the user's area. A user who is already logged in
 * goes straight to the home page. While preloading (hovering a link), it never starts a login.
 */
export function openAuthPage(auth: AuthState, page: 'login' | 'signup', preload = false): void {
  if (auth.authenticated) {
    throw redirect({ to: '/' })
  }
  if (preload) {
    return
  }
  // Replace /login in the history: the browser's back button on Keycloak's page must not return here and reopen it
  if (page === 'login') {
    auth.login('/', { replace: true })
  } else {
    auth.register('/', { replace: true })
  }
}
