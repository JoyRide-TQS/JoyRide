import { createFileRoute } from '@tanstack/react-router'
import { SystemHealthPage } from '../../pages/admin/SystemHealthPage'

/** Whether each component of the platform is up, and its outages (SCRUM-46). */
export const Route = createFileRoute('/admin/health')({
  component: SystemHealthPage,
})
