import { createFileRoute } from '@tanstack/react-router'
import { CompaniesPage } from '../../pages/admin/CompaniesPage'

/** The companies of the platform and their first operators (SCRUM-48). */
export const Route = createFileRoute('/admin/companies')({
  component: CompaniesPage,
})
