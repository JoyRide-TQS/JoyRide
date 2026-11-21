import { createFileRoute, redirect } from '@tanstack/react-router'
import { LoginPage } from '../pages/LoginPage'
import { ROLE_AREAS } from '../utils/roleAreas'

/**
 * Login page. A logged-in user with a single role goes straight to the area of that role;
 * users with several roles choose one on the page.
 */
export const Route = createFileRoute('/login')({
  beforeLoad: ({ context }) => {
    const roles = context.auth.user?.roles ?? []
    if (roles.length === 1) {
      throw redirect({ to: ROLE_AREAS[roles[0]].to })
    }
  },
  component: LoginPage,
})
