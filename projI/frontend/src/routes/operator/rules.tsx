import { createFileRoute } from '@tanstack/react-router'
import { RulesPage } from '../../pages/operator/RulesPage'

/** The rules of use of the operator's company (SCRUM-70). */
export const Route = createFileRoute('/operator/rules')({
  component: RulesPage,
})
