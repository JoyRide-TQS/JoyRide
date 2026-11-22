import { createFileRoute, redirect } from '@tanstack/react-router'

/** The operator's area opens on its first page, the hubs. */
export const Route = createFileRoute('/operator/')({
  beforeLoad: () => {
    throw redirect({ to: '/operator/hubs', replace: true })
  },
})
