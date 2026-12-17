import { Link, type LinkProps } from '@tanstack/react-router'
import { useState, type ReactNode } from 'react'

interface CountLinkProps {
  to: LinkProps['to']
  label: string
  icon: ReactNode
  count: number
  /** The count is known: nothing is shown as new before that */
  loaded: boolean
}

/**
 * An icon in the header with a count (the cart, the notifications). When the count grows, the icon wiggles and the
 * number pops.
 */
export function CountLink({ to, label, icon, count, loaded }: CountLinkProps) {
  // The count already shown, and how many times it grew: a new key restarts the animation. Nothing moves on the first
  // load, nor when the count goes down.
  const [shown, setShown] = useState<number | null>(null)
  const [bumps, setBumps] = useState(0)
  if (loaded && count !== shown) {
    if (shown !== null && count > shown) {
      setBumps(bumps + 1)
    }
    setShown(count)
  }

  return (
    <Link
      to={to}
      aria-label={label}
      title={label}
      className="relative flex items-center p-1.5 text-brand-navy hover:text-brand-orange-dark focus-visible:outline-2 focus-visible:outline-brand-navy"
    >
      <span key={bumps} className={bumps > 0 ? 'count-bump inline-flex' : 'inline-flex'}>
        {icon}
      </span>
      {count > 0 && (
        <span
          key={`count-${bumps}`}
          aria-hidden
          className={`absolute -top-1 -right-1.5 flex h-5 min-w-5 items-center justify-center rounded-full bg-brand-orange px-1 text-xs font-semibold text-brand-navy ${bumps > 0 ? 'count-pop' : ''}`}
        >
          {count > 99 ? '99+' : count}
        </span>
      )}
    </Link>
  )
}
