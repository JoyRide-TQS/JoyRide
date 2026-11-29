import { useCart } from '../../../hooks/useCart'
import { CountLink } from '../../layout/CountLink'
import { CartIcon } from '../../shared/icons'

/**
 * The cart in the header, for tourists (SCRUM-62): its icon with the number of items. When an item is added (a trip
 * or an itinerary was just booked), the cart wiggles and the number pops, so the tourist sees where to pay.
 */
export function CartButton() {
  const { items, loaded } = useCart()
  const count = items.length
  return (
    <CountLink
      to="/tourist/cart"
      label={`Cart, ${count} ${count === 1 ? 'item' : 'items'}`}
      icon={<CartIcon className="h-6 w-6" />}
      count={count}
      loaded={loaded}
    />
  )
}
