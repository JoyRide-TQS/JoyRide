import { createFileRoute } from '@tanstack/react-router'
import { AccountsPage } from '../../pages/admin/AccountsPage'

/** Every account, its roles and status (SCRUM-48). */
export const Route = createFileRoute('/admin/accounts')({
  component: AccountsPage,
})
