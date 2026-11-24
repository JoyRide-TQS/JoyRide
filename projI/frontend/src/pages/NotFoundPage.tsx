import { Link } from '@tanstack/react-router'
import { ErrorPage } from '../components/errors/ErrorPage'
import { primaryButton, secondaryButton } from '../components/operator/ui'

/** 404: no page at this address (the router's notFoundComponent). */
export function NotFoundPage() {
  return (
    <ErrorPage
      code={404}
      title="This stop isn't on the route"
      message="The page you're looking for moved or never existed. Check the address, or head back to familiar roads."
      scene="lost"
      tabTitle="Page not found"
      actions={
        <>
          <Link to="/" className={primaryButton}>
            Back to the home page
          </Link>
          <Link to="/tourist" className={secondaryButton}>
            Find a trip
          </Link>
        </>
      }
    />
  )
}
