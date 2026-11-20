import { createFileRoute } from '@tanstack/react-router'
import { OperatorLayout } from '../../pages/operator/OperatorLayout'
import { requireRole } from '../../utils/requireRole'

/** Layout route for every URL under /operator; only operators may open it. */
export const Route = createFileRoute('/operator')({
  beforeLoad: ({ context }) => requireRole(context.auth, 'OPERATOR'),
  component: OperatorLayout,
})
