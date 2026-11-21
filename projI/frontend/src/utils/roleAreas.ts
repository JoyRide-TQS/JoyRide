import type { Role } from '../contexts/AuthContext'

/** The area of the web UI where each role lands after logging in. */
export const ROLE_AREAS: Record<Role, { to: '/tourist' | '/operator' | '/admin'; label: string }> = {
  TOURIST: { to: '/tourist', label: 'Tourist area' },
  OPERATOR: { to: '/operator', label: 'Operator area' },
  ADMIN: { to: '/admin', label: 'Admin area' },
}
