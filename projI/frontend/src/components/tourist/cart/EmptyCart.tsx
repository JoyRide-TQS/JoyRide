import { Link } from '@tanstack/react-router'
import { EmptyCartIcon } from '../../shared/icons'

/** Nothing to pay: where to go to book something. */
export function EmptyCart() {
  return (
    <div className="flex flex-col items-center px-6 py-12 text-center">
      <div className="flex flex-col items-center gap-5 sm:flex-row sm:text-left">
        <EmptyCartIcon className="h-20 w-24 text-gray-400" />
        <div>
          <p className="text-lg font-semibold text-brand-navy">Your cart is empty</p>
          <p className="mt-1 text-gray-600">Book a trip or an itinerary and it waits here for you to pay.</p>
        </div>
      </div>
      <div className="mt-8 flex w-full max-w-xs flex-col gap-3">
        <Link
          to="/tourist"
          className="clip-corners bg-brand-navy px-5 py-3 font-semibold text-white hover:bg-brand-navy/85"
        >
          Find trips
        </Link>
        <Link
          to="/tourist/itinerary"
          className="clip-corners border border-gray-300 px-5 py-3 font-semibold text-brand-navy hover:bg-gray-50"
        >
          Make an itinerary
        </Link>
      </div>
    </div>
  )
}
