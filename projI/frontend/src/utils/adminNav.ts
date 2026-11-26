/**
 * The admin's pages, in two groups: managing who uses JoyRide (companies and accounts, SCRUM-48) and the system itself
 * (its health and the admins' notifications, SCRUM-46). AdminNav shows them in one bar. Add an admin page to its group
 * when its route is created.
 */
export type AdminPath = '/admin/companies' | '/admin/accounts' | '/admin/health' | '/admin/notifications'

export interface AdminNavGroup {
  label: string
  pages: { to: AdminPath; label: string }[]
}

export const ADMIN_NAV: AdminNavGroup[] = [
  {
    label: 'Management',
    pages: [
      { to: '/admin/companies', label: 'Companies' },
      { to: '/admin/accounts', label: 'Accounts' },
    ],
  },
  {
    label: 'System',
    pages: [
      { to: '/admin/health', label: 'Health' },
      { to: '/admin/notifications', label: 'Notifications' },
    ],
  },
]
