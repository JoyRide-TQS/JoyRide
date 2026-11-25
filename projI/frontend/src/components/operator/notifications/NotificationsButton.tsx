import { Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useProblemReports } from '../../../hooks/useProblemReports'
import { MessageIcon } from '../../tourist/icons'

/**
 * The operator's notifications in the header (SCRUM-65): a message icon with the number left to read. When one
 * arrives, the icon wiggles and the number pops, like the tourist's cart (CartButton).
 */
export function NotificationsButton() {
  const { unread, loaded } = useProblemReports()
  // The count already shown, and how many times it grew: a new key restarts the animation. Nothing moves on the first
  // load, nor when a message is read.
  const [shown, setShown] = useState<number | null>(null)
  const [bumps, setBumps] = useState(0)
  if (loaded && unread !== shown) {
    if (shown !== null && unread > shown) {
      setBumps(bumps + 1)
    }
    setShown(unread)
  }

  const label = `Notifications, ${unread} left to read`
  return (
    <Link
      to="/operator/notifications"
      aria-label={label}
      title={label}
      className="relative flex items-center p-1.5 text-brand-navy hover:text-brand-orange focus-visible:outline-2 focus-visible:outline-brand-navy"
    >
      <span key={bumps} className={bumps > 0 ? 'cart-bump inline-flex' : 'inline-flex'}>
        <MessageIcon className="h-6 w-6" />
      </span>
      {unread > 0 && (
        <span
          key={`count-${bumps}`}
          aria-hidden
          className={`absolute -top-1 -right-1.5 flex h-5 min-w-5 items-center justify-center rounded-full bg-brand-orange px-1 text-xs font-semibold text-brand-navy ${bumps > 0 ? 'cart-count-pop' : ''}`}
        >
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  )
}
