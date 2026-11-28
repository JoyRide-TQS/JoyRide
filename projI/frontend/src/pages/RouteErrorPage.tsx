import { Link, useRouter, type ErrorComponentProps } from '@tanstack/react-router'
import { useQueryErrorResetBoundary } from '@tanstack/react-query'
import { ErrorPage } from '../components/errors/ErrorPage'
import { primaryButton, secondaryButton } from '../components/shared/ui'
import { ApiError, apiErrorMessage } from '../services/ApiError'
import { ForbiddenError } from '../utils/ForbiddenError'
import { ForbiddenPage } from './ForbiddenPage'
import { NotFoundPage } from './NotFoundPage'

/**
 * The router's error page (defaultErrorComponent): a page that crashed or could not load. Another role's area shows
 * the 403 page; the API's 403 and 404 their pages; no connection to the server (ApiError 0) its own page; anything
 * else the 500 page. "Try again" loads the page again.
 */
export function RouteErrorPage({ error, reset }: ErrorComponentProps) {
  const router = useRouter()
  const queryReset = useQueryErrorResetBoundary()

  if (error instanceof ForbiddenError) return <ForbiddenPage requiredRole={error.requiredRole} />
  if (error instanceof ApiError && error.status === 403) return <ForbiddenPage />
  if (error instanceof ApiError && error.status === 404) return <NotFoundPage />

  function retry() {
    queryReset.reset()
    reset()
    void router.invalidate()
  }

  const actions = (
    <>
      <button type="button" className={primaryButton} onClick={retry}>
        Try again
      </button>
      <Link to="/" className={secondaryButton}>
        Back to the home page
      </Link>
    </>
  )

  if (error instanceof ApiError && error.status === 0) {
    return (
      <ErrorPage
        title="Can't reach JoyRide right now"
        message="Check your internet connection. We'll pick up right where you left off."
        scene="offline"
        tabTitle="No connection"
        actions={actions}
        details={error}
        alert
      />
    )
  }
  return (
    <ErrorPage
      code={500}
      title="We hit a bump in the road"
      message={apiErrorMessage(error, 'Something went wrong on our side. Try again in a moment.')}
      scene="broken"
      tabTitle="Something went wrong"
      actions={actions}
      details={error}
      alert
    />
  )
}
