import { createFileRoute } from '@tanstack/react-router'
import { AdminLayout } from '../../pages/admin/AdminLayout'

/** Layout route for every URL under /admin. */
export const Route = createFileRoute('/admin')({
  component: AdminLayout,
})
