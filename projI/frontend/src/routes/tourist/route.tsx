import { createFileRoute } from '@tanstack/react-router'
import { TouristLayout } from '../../pages/tourist/TouristLayout'
import { requireRole } from '../../utils/requireRole'

/** Layout route for every URL under /tourist; only tourists may open it. */
export const Route = createFileRoute('/tourist')({
  beforeLoad: ({ context, location, preload }) => requireRole(context.auth, 'TOURIST', location.href, preload),
  component: TouristLayout,
})
