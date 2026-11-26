import { isRedirect } from '@tanstack/react-router'
import { describe, expect, it, vi } from 'vitest'
import type { AuthState, Role } from '../../contexts/AuthContext'
import { authAs } from '../../test/renderWithRouter'
import { ForbiddenError } from '../../utils/ForbiddenError'
import { Route } from './route'

/** The /admin route's guard, as the router calls it before opening any admin page. */
function openAdminAs(auth: AuthState) {
  const beforeLoad = Route.options.beforeLoad as unknown as (args: {
    context: { auth: AuthState }
    location: { href: string }
    preload: boolean
  }) => void
  return () => beforeLoad({ context: { auth }, location: { href: '/admin/health' }, preload: false })
}

describe('the admin area', () => {
  it('opens for an admin', () => {
    expect(openAdminAs(authAs(['ADMIN']))).not.toThrow()
  })

  it.each<Role[]>([['TOURIST'], ['OPERATOR'], ['TOURIST', 'OPERATOR']])('is refused to %s (403 page)', (...roles) => {
    expect(openAdminAs(authAs(roles))).toThrow(ForbiddenError)
  })

  it('sends someone who is not logged in to the login page, then back to the page they asked for', () => {
    const login = vi.fn()
    const anonymous: AuthState = { ...authAs([]), user: null, authenticated: false, login }

    let thrown: unknown
    try {
      openAdminAs(anonymous)()
    } catch (error) {
      thrown = error
    }

    expect(isRedirect(thrown)).toBe(true)
    expect(login).toHaveBeenCalledWith('/admin/health')
  })
})
