import { createFileRoute } from '@tanstack/react-router'
import { AdminLayout } from '../../pages/admin/AdminLayout'
import { requireRole } from '../../utils/requireRole'

/** Layout route for every URL under /admin; only admins may open it. */
export const Route = createFileRoute('/admin')({
  beforeLoad: ({ context }) => requireRole(context.auth, 'ADMIN'),
  component: AdminLayout,
})
