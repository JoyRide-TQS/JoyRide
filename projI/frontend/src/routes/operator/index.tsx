import { createFileRoute } from '@tanstack/react-router'
import { OperatorHomePage } from '../../pages/operator/OperatorHomePage'

export const Route = createFileRoute('/operator/')({
  component: OperatorHomePage,
})
