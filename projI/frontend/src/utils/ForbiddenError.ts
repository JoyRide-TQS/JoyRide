import type { Role } from '../contexts/AuthContext'

/**
 * A logged-in user opened a page of another role's area (see requireRole). The router shows the 403 page for it
 * (RouteErrorPage), so the user sees why they can't go in, instead of landing somewhere else without a word.
 */
export class ForbiddenError extends Error {
  readonly requiredRole: Role

  constructor(requiredRole: Role) {
    super(`This page is only for the ${requiredRole} role.`)
    this.name = 'ForbiddenError'
    this.requiredRole = requiredRole
  }
}
