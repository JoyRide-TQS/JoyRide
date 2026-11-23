import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'
import { CartItemCard } from '../../components/tourist/cart/CartItemCard'
import { EmptyCart } from '../../components/tourist/cart/EmptyCart'
import { OrderSummary } from '../../components/tourist/cart/OrderSummary'
import { ClockIcon } from '../../components/tourist/icons'
import { useCart } from '../../hooks/useCart'
import { apiErrorMessage } from '../../services/ApiError'
import { cartKeys, payCart, paymentKeys } from '../../services/cart'
import { bookingIdsOf } from '../../utils/cart'

/**
 * The tourist's cart (SCRUM-62): their unpaid bookings, each single trip as an item and each itinerary as one item
 * (paid in one step, BR25), with the total and Checkout, which pays everything in one payment. Items leave the cart
 * when their 15 minutes to pay are over (BR15).
 */
export function CartPage() {
  const cart = useCart()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const checkout = useMutation({
    mutationFn: () => payCart(bookingIdsOf(cart.items)),
    onSuccess: (payment) => {
      queryClient.setQueryData(paymentKeys.one(payment.id), payment)
      void navigate({ to: '/tourist/checkout/$paymentId', params: { paymentId: payment.id } })
    },
    // e.g. an item expired meanwhile: show the cart as it is now
    onError: () => void queryClient.invalidateQueries({ queryKey: cartKeys.all }),
  })
  const empty = cart.loaded && cart.items.length === 0

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <nav aria-label="Breadcrumb" className="text-sm text-gray-500">
        <Link to="/tourist" className="hover:text-brand-orange">
          Search
        </Link>
        <span aria-hidden className="mx-2">
          ›
        </span>
        <span aria-current="page" className="text-brand-navy">
          Cart
        </span>
      </nav>
      <h1 className="mt-2 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Your cart</h1>

      <div className="mt-8 grid gap-8 lg:grid-cols-12 lg:items-start lg:gap-10">
        <section aria-label="Items in your cart" className="lg:col-span-8">
          {cart.isPending && <LoadingCart />}
          {cart.error && <CartError message={apiErrorMessage(cart.error, cart.error.message)} onRetry={cart.refetch} />}
          {empty && <EmptyCart />}
          {cart.items.length > 0 && (
            <>
              <p className="flex items-center gap-3 border-l-4 border-brand-orange bg-brand-yellow/15 px-4 py-3 text-sm text-gray-800">
                <ClockIcon className="h-5 w-5 shrink-0 text-brand-navy" />
                Your seats are held for 15 minutes after booking. Items you do not pay by then leave the cart.
              </p>
              <ul className="mt-4 space-y-4">
                {cart.items.map((item) => (
                  <li key={item.key}>
                    <CartItemCard item={item} now={cart.now} />
                  </li>
                ))}
              </ul>
            </>
          )}
        </section>

        <aside className="lg:sticky lg:top-8 lg:col-span-4">
          <OrderSummary
            itemCount={cart.items.length}
            total={cart.total}
            pending={checkout.isPending}
            error={checkout.isError ? apiErrorMessage(checkout.error, 'Could not start the payment.') : null}
            onCheckout={() => checkout.mutate()}
          />
        </aside>
      </div>
    </div>
  )
}

function LoadingCart() {
  return (
    <div aria-label="Loading your cart" className="space-y-4 motion-safe:animate-pulse">
      <div className="h-12 bg-gray-200" />
      <div className="h-32 bg-gray-200" />
      <div className="h-32 bg-gray-200" />
    </div>
  )
}

function CartError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div role="alert" className="border border-red-300 bg-red-50 px-6 py-5 text-red-800">
      <p className="font-semibold">Could not load your cart</p>
      <p className="mt-1 text-sm">{message}</p>
      <button
        type="button"
        onClick={onRetry}
        className="clip-corners mt-4 bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85"
      >
        Try again
      </button>
    </div>
  )
}
