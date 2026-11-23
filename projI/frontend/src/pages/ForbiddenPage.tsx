import { Link } from '@tanstack/react-router'
import { ErrorPage } from '../components/errors/ErrorPage'
import { primaryButton, secondaryButton } from '../components/operator/ui'
import type { Role } from '../contexts/AuthContext'
import { useAuth } from '../hooks/useAuth'
import { ROLE_AREAS } from '../utils/roleAreas'

/** "operators", "tourists", "admins": who an area is for. */
const ROLE_NOUNS: Record<Role, { one: string; many: string }> = {
  TOURIST: { one: 'a tourist', many: 'tourists' },
  OPERATOR: { one: 'an operator', many: 'operators' },
  ADMIN: { one: 'an admin', many: 'admins' },
}

/**
 * 403: the logged-in user opened another role's area (requireRole), or the API refused them. It says who the area is
 * for and who they are logged in as, and leads to their own area, or to the login page with another account (they
 * are logged out first, so Keycloak asks who they are instead of reusing the current session).
 */
export function ForbiddenPage({ requiredRole }: { requiredRole?: Role }) {
  const { user, logout } = useAuth()
  const ownRole = user?.roles[0]
  const title = requiredRole ? `This area is for ${ROLE_NOUNS[requiredRole].many}` : "You can't open this page"
  const message = user
    ? `You're logged in as ${user.name}${ownRole ? `, ${ROLE_NOUNS[ownRole].one}` : ''}. Log in with another account to go in.`
    : 'Your account has no access to this page. Log in with another account to go in.'

  return (
    <ErrorPage
      code={403}
      title={title}
      message={message}
      scene="blocked"
      tabTitle="No access"
      actions={
        <>
          {ownRole ? (
            <Link to={ROLE_AREAS[ownRole].to} className={primaryButton}>
              Go to your area
            </Link>
          ) : (
            <Link to="/" className={primaryButton}>
              Back to the home page
            </Link>
          )}
          <button type="button" className={secondaryButton} onClick={() => logout('/login')}>
            Log in with another account
          </button>
        </>
      }
    />
  )
}
