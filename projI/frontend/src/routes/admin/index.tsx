import { createFileRoute, redirect } from '@tanstack/react-router'

/** The admin's area opens on its first page, the companies. */
export const Route = createFileRoute('/admin/')({
  beforeLoad: () => {
    throw redirect({ to: '/admin/companies', replace: true })
  },
})
