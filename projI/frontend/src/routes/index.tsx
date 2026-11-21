import { createFileRoute, redirect } from '@tanstack/react-router'
import { HomePage } from '../pages/HomePage'
import { ROLE_AREAS } from '../utils/roleAreas'

/**
 * Home page. Keycloak returns here after login and sign-up: a user with one role goes straight to the area
 * of that role. Logged-out users, and accounts without a role or refused, stay here.
 */
export const Route = createFileRoute('/')({
  beforeLoad: ({ context }) => {
    const roles = context.auth.user?.roles ?? []
    if (roles.length === 1) {
      throw redirect({ to: ROLE_AREAS[roles[0]].to })
    }
  },
  component: HomePage,
})
