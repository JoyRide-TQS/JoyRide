import { createFileRoute } from '@tanstack/react-router'
import { LegalPage } from '../pages/LegalPage'

export const Route = createFileRoute('/terms')({
  component: () => <LegalPage title="Terms and conditions" />,
})
