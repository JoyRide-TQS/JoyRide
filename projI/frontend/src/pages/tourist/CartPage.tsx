import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'
import { useState } from 'react'
import { CartItemCard } from '../../components/tourist/cart/CartItemCard'
import { EmptyCart } from '../../components/tourist/cart/EmptyCart'
import { OrderSummary } from '../../components/tourist/cart/OrderSummary'
import { RemoveFromCartDialog } from '../../components/tourist/cart/RemoveFromCartDialog'
import { useCartRemoval } from '../../components/tourist/cart/useCartRemoval'
import { ClockIcon, CloseIcon } from '../../components/tourist/icons'
import { Toast } from '../../components/tourist/Toast'
import { useCart } from '../../hooks/useCart'
import { apiErrorMessage } from '../../services/ApiError'
import { cartKeys, payCart, paymentKeys } from '../../services/cart'
import { bookingIdsOf } from '../../utils/cart'

/**
 * The tourist's cart (SCRUM-62): their unpaid bookings, each single trip as an item and each itinerary as one item
 * (paid in one step, BR25), with the total and Checkout, which pays everything in one payment. Items leave the cart
 * when their 15 minutes to pay are over (BR15), or when the tourist removes them with × (SCRUM-61): a single trip, a
 * whole itinerary or one trip of it, cancelled after the tourist confirms.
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
  const removal = useCartRemoval()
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
              <HoldNotice />
              <ul className="space-y-4">
                {cart.items.map((item) => (
                  <li key={item.key}>
                    <CartItemCard item={item} now={cart.now} onRemove={removal.ask} removing={removal.removing} />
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

      <RemoveFromCartDialog
        removal={removal.asking}
        removing={removal.removing}
        onConfirm={removal.confirm}
        onClose={removal.dismiss}
      />
      {removal.toast && <Toast key={removal.toast.id} message={removal.toast.message} onClose={removal.closeToast} />}
    </div>
  )
}

/** Remembered for the browser tab, so the notice does not come back on every visit to the cart. */
const HOLD_NOTICE_CLOSED = 'joyride.cart.holdNoticeClosed'

/** BR15, said once: unpaid items leave the cart after 15 minutes. The tourist can close it. */
function HoldNotice() {
  const [closed, setClosed] = useState(() => readFlag(HOLD_NOTICE_CLOSED))
  if (closed) return null

  function close() {
    setClosed(true)
    writeFlag(HOLD_NOTICE_CLOSED)
  }

  return (
    <div className="mb-4 flex items-center gap-3 border-l-4 border-brand-orange bg-brand-yellow/15 py-3 pr-2 pl-4 text-sm text-gray-800">
      <ClockIcon className="h-5 w-5 shrink-0 text-brand-navy" />
      <p className="flex-1">Your seats are held for 15 minutes after booking. Items you do not pay by then leave the cart.</p>
      <button
        type="button"
        onClick={close}
        aria-label="Close this notice"
        className="flex h-8 w-8 shrink-0 items-center justify-center text-gray-500 hover:bg-brand-yellow/30 hover:text-brand-navy"
      >
        <CloseIcon className="h-4 w-4" />
      </button>
    </div>
  )
}

/** sessionStorage can be unavailable (e.g. blocked site data): the notice then just shows again. */
function readFlag(key: string): boolean {
  try {
    return sessionStorage.getItem(key) === 'true'
  } catch {
    return false
  }
}

function writeFlag(key: string) {
  try {
    sessionStorage.setItem(key, 'true')
  } catch {
    // Not remembered: closed until the page is opened again
  }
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
