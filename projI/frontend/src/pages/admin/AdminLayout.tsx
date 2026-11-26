import { Outlet } from '@tanstack/react-router'
import { AdminNav } from '../../components/admin/AdminNav'

/** Wraps every admin page: the admin's navigation (AdminNav) on top, the current page in the Outlet. */
export function AdminLayout() {
  return (
    <div>
      <AdminNav />
      <Outlet />
    </div>
  )
}
