import { createFileRoute } from '@tanstack/react-router'
import { LegalPage } from '../pages/LegalPage'
import { PRIVACY } from '../pages/legal/legalTexts'

export const Route = createFileRoute('/privacy')({
  component: () => <LegalPage text={PRIVACY} />,
})
