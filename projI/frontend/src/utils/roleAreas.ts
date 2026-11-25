import type { LinkProps } from '@tanstack/react-router'
import type { Role } from '../contexts/AuthContext'

/** The area of the web UI where each role lands after logging in. */
export const ROLE_AREAS: Record<Role, { to: '/tourist' | '/operator' | '/admin'; label: string }> = {
  TOURIST: { to: '/tourist', label: 'Tourist area' },
  OPERATOR: { to: '/operator', label: 'Operator area' },
  ADMIN: { to: '/admin', label: 'Admin area' },
}

/**
 * The pages of each area, shown in the navbar while the user is in that area. The first one is the area's landing
 * page. Add a page here when its route is created.
 */
export const AREA_PAGES: Record<Role, { to: LinkProps['to']; label: string }[]> = {
  TOURIST: [
    { to: '/tourist', label: 'Search' },
    { to: '/tourist/itinerary', label: 'Make your itinerary' },
    { to: '/tourist/notifications', label: 'Notifications' },
  ],
  OPERATOR: [
    { to: '/operator/dashboard', label: 'Dashboard' },
    { to: '/operator/trips', label: 'Trips' },
    { to: '/operator/hubs', label: 'Hubs' },
    { to: '/operator/vehicles', label: 'Vehicles' },
    { to: '/operator/drivers', label: 'Drivers' },
    { to: '/operator/maintenance', label: 'Maintenance' },
    { to: '/operator/rules', label: 'Rules' },
    { to: '/operator/revenue', label: 'Revenue' },
  ],
  ADMIN: [
    { to: '/admin/companies', label: 'Companies' },
    { to: '/admin/accounts', label: 'Accounts' },
  ],
}
