import { Link } from '@tanstack/react-router'

export function NotFoundPage() {
  return (
    <section>
      <h1>Page not found</h1>
      <Link to="/">Back to the home page</Link>
    </section>
  )
}
