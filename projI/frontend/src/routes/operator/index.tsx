import { createFileRoute, redirect } from '@tanstack/react-router'

/** The operator's area opens on its first page, the dashboard (SCRUM-69). */
export const Route = createFileRoute('/operator/')({
  beforeLoad: () => {
    throw redirect({ to: '/operator/dashboard', replace: true })
  },
})
