import { createFileRoute } from '@tanstack/react-router'
import { OperatorLayout } from '../../pages/operator/OperatorLayout'

/** Layout route for every URL under /operator. */
export const Route = createFileRoute('/operator')({
  component: OperatorLayout,
})
