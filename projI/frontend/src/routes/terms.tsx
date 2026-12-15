import { createFileRoute } from '@tanstack/react-router'
import { LegalPage } from '../pages/LegalPage'
import { TERMS } from '../pages/legal/legalTexts'

export const Route = createFileRoute('/terms')({
  component: () => <LegalPage text={TERMS} />,
})
