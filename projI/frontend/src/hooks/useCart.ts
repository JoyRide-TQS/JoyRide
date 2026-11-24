import { useQuery } from '@tanstack/react-query'
import { cartKeys, getCart } from '../services/cart'
import { type CartItem, cartTotal, toCartItems } from '../utils/cart'
import { useAuth } from './useAuth'
import { useNow } from './useNow'

/** The cart is checked again this often, so bookings that expired or were paid elsewhere leave it. */
const REFRESH_MS = 30_000

/**
 * The logged-in tourist's cart (SCRUM-62): their unpaid bookings, as items. Items whose 15 minutes to pay are over
 * (BR15) leave it at once, without waiting for the next refresh. Not loaded for other roles.
 */
export function useCart() {
  const { hasRole } = useAuth()
  const isTourist = hasRole('TOURIST')
  const query = useQuery({
    queryKey: cartKeys.all,
    queryFn: ({ signal }) => getCart(signal),
    enabled: isTourist,
    refetchInterval: REFRESH_MS,
  })
  const now = useNow(5_000)
  const live = (query.data ?? []).filter((booking) => new Date(booking.expiresAt).getTime() > now)
  const items: CartItem[] = toCartItems(live)
  return {
    items,
    total: cartTotal(items),
    now,
    isTourist,
    loaded: query.isSuccess,
    isPending: query.isPending && isTourist,
    error: query.error,
    refetch: query.refetch,
  }
}
