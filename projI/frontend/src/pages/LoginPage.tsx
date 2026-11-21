import { Link } from '@tanstack/react-router'
import { useAuth } from '../hooks/useAuth'
import { ROLE_AREAS } from '../utils/roleAreas'

const buttonClass = 'rounded-md px-4 py-2 font-medium'
const primaryButton = `${buttonClass} bg-blue-600 text-white hover:bg-blue-700`
const secondaryButton = `${buttonClass} border border-gray-300 hover:bg-gray-50`

/**
 * Login page: sign-up and login happen on Keycloak's pages. Users with one role never stay here
 * (see routes/login.tsx); it shows why an account was refused, or lets users with several roles choose an area.
 */
export function LoginPage() {
  const { user, authenticated, error, login, register, logout } = useAuth()

  if (!authenticated) {
    return (
      <section className="mx-auto max-w-md p-8">
        <h1 className="text-2xl font-bold">Log in to JoyRide</h1>
        <p className="mt-2 text-gray-600">Use your JoyRide account, or create one to book tourist services.</p>
        <div className="mt-6 flex gap-3">
          <button type="button" className={primaryButton} onClick={() => login('/login')}>
            Log in
          </button>
          <button type="button" className={secondaryButton} onClick={() => register('/login')}>
            Create account
          </button>
        </div>
      </section>
    )
  }

  if (error || !user || user.roles.length === 0) {
    return (
      <section className="mx-auto max-w-md p-8">
        <h1 className="text-2xl font-bold">We could not open your account</h1>
        <p role="alert" className="mt-4 rounded-md border border-red-300 bg-red-50 p-3 text-red-800">
          {error ?? 'Your account has no access to JoyRide.'}
        </p>
        <button type="button" className={`${secondaryButton} mt-6`} onClick={logout}>
          Log out
        </button>
      </section>
    )
  }

  return (
    <section className="mx-auto max-w-md p-8">
      <h1 className="text-2xl font-bold">Where do you want to go?</h1>
      <nav className="mt-6 flex flex-wrap gap-3">
        {user.roles.map((role) => (
          <Link key={role} to={ROLE_AREAS[role].to} className={primaryButton}>
            {ROLE_AREAS[role].label}
          </Link>
        ))}
      </nav>
    </section>
  )
}
