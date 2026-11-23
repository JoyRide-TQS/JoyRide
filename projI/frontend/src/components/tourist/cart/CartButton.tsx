import { Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useCart } from '../../../hooks/useCart'
import { CartIcon } from '../icons'

/**
 * The cart in the header, for tourists (SCRUM-62): its icon with the number of items. When an item is added (a trip
 * or an itinerary was just booked), the cart wiggles and the number pops, so the tourist sees where to pay.
 */
export function CartButton() {
  const { items, loaded } = useCart()
  const count = items.length
  // The count already shown, and how many times the cart grew: a new key restarts the animation. Nothing moves on the
  // first load, nor when an item leaves the cart (paid or expired).
  const [shown, setShown] = useState<number | null>(null)
  const [bumps, setBumps] = useState(0)
  if (loaded && count !== shown) {
    if (shown !== null && count > shown) {
      setBumps(bumps + 1)
    }
    setShown(count)
  }

  const label = `Cart, ${count} ${count === 1 ? 'item' : 'items'}`
  return (
    <Link
      to="/tourist/cart"
      aria-label={label}
      title={label}
      className="relative flex items-center p-1.5 text-brand-navy hover:text-brand-orange focus-visible:outline-2 focus-visible:outline-brand-navy"
    >
      <span key={bumps} className={bumps > 0 ? 'cart-bump inline-flex' : 'inline-flex'}>
        <CartIcon className="h-6 w-6" />
      </span>
      {count > 0 && (
        <span
          key={`count-${bumps}`}
          aria-hidden
          className={`absolute -top-1 -right-1.5 flex h-5 min-w-5 items-center justify-center rounded-full bg-brand-orange px-1 text-xs font-semibold text-brand-navy ${bumps > 0 ? 'cart-count-pop' : ''}`}
        >
          {count}
        </span>
      )}
    </Link>
  )
}
