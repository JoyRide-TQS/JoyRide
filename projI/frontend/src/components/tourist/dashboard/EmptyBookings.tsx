import { Link } from '@tanstack/react-router'
import { CalendarIcon } from '../../shared/icons'
import type { BookingTab } from './BookingTabs'

/** AC3: no bookings in this tab, which is not an error: where to go to book something. */
export function EmptyBookings({ tab }: { tab: BookingTab }) {
  const { title, text } =
    tab === 'active'
      ? { title: 'No upcoming trips', text: 'Trips you book and pay for will show here until you take them.' }
      : { title: 'No past trips yet', text: 'Trips you have taken will show here.' }
  return (
    <div className="flex flex-col items-center border border-dashed border-gray-300 bg-white px-6 py-12 text-center">
      <CalendarIcon className="h-12 w-12 text-gray-400" />
      <p className="mt-4 text-lg font-semibold text-brand-navy">{title}</p>
      <p className="mt-1 max-w-sm text-gray-600">{text}</p>
      <div className="mt-6 flex flex-wrap justify-center gap-3">
        <Link to="/tourist" className="clip-corners bg-brand-navy px-5 py-3 font-semibold text-white hover:bg-brand-navy/85">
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
