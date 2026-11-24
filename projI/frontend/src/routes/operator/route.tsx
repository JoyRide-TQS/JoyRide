import { createFileRoute } from '@tanstack/react-router'
import { OperatorLayout } from '../../pages/operator/OperatorLayout'
import { requireRole } from '../../utils/requireRole'

/** Layout route for every URL under /operator; only operators may open it. */
export const Route = createFileRoute('/operator')({
  beforeLoad: ({ context, location, preload }) => requireRole(context.auth, 'OPERATOR', location.href, preload),
  component: OperatorLayout,
})
