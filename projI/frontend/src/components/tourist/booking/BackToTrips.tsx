import { Link, useCanGoBack, useRouter } from '@tanstack/react-router'
import { ChevronIcon } from '../../shared/icons'

const LINK_CLASS =
  'inline-flex items-center gap-1 text-sm font-medium text-gray-600 hover:text-brand-navy focus-visible:outline-2 focus-visible:outline-brand-navy'

/** Back to the search the tourist came from (with its filters), or to the search when the page was opened directly. */
export function BackToTrips() {
  const router = useRouter()
  const canGoBack = useCanGoBack()

  if (canGoBack) {
    return (
      <button type="button" onClick={() => router.history.back()} className={LINK_CLASS}>
        <ChevronIcon direction="left" className="h-4 w-4" />
        Back to trips
      </button>
    )
  }
  return (
    <Link to="/tourist" className={LINK_CLASS}>
      <ChevronIcon direction="left" className="h-4 w-4" />
      Back to trips
    </Link>
  )
}
