import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { useCallback, useState } from 'react'
import { AboutTrip } from '../../components/tourist/booking/AboutTrip'
import { TripRouteSection } from '../../components/tourist/booking/TripRouteSection'
import { BackToTrips } from '../../components/tourist/booking/BackToTrips'
import { BookingConfirmation } from '../../components/tourist/booking/BookingConfirmation'
import { BookingPanel } from '../../components/tourist/booking/BookingPanel'
import { MobileBookingBar } from '../../components/tourist/booking/MobileBookingBar'
import { AddToItinerary } from '../../components/tourist/itinerary/AddToItinerary'
import { LoadingTrip, TripError } from '../../components/tourist/booking/TripPageStates'
import { Toast } from '../../components/tourist/Toast'
import { TripImage } from '../../components/tourist/TripImage'
import { bookSeats } from '../../services/bookings'
import { cartKeys } from '../../services/cart'
import { getTrip, tripKeys } from '../../services/trips'
import type { TripDetails } from '../../types/trip'
import { maxBookableSeats } from '../../utils/booking'
import { vehicleLabel } from '../../utils/tripFormat'

const route = getRouteApi('/tourist/trips/$tripId')

/**
 * A trip's own page (SCRUM-59), opened from the search: the trip's image and details on the left, and on the right the
 * panel to book seats on it, with the total following the number of seats. The trip's date is fixed (a trip is one
 * departure); "Other dates" searches the same departure point and vehicle type. Booking creates an unpaid booking that
 * holds the seats for 15 minutes (BR15); paying it, and changing it, belong to other stories. Below the panel, the
 * trip can be added to the tourist's itinerary (SCRUM-60).
 */
export function TripBookingPage() {
  const { tripId } = route.useParams()
  const trip = useQuery({
    queryKey: tripKeys.detail(tripId),
    queryFn: ({ signal }) => getTrip(tripId, signal),
  })

  return (
    <div className="mx-auto max-w-[100rem] px-6 pt-8 pb-32 md:pb-16 lg:px-16">
      <BackToTrips />
      {trip.isPending && <LoadingTrip />}
      {trip.isError && <TripError error={trip.error} onRetry={() => void trip.refetch()} />}
      {trip.data && <TripView trip={trip.data} />}
    </div>
  )
}

/** The loaded trip: its details, and the seats the tourist chooses and books. */
function TripView({ trip }: { trip: TripDetails }) {
  const queryClient = useQueryClient()
  const [seats, setSeats] = useState(1)
  // A message over the page, e.g. when the tourist reaches the limit of seats per person; the id restarts its countdown
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const notify = (message: string) => setToast((previous) => ({ id: (previous?.id ?? 0) + 1, message }))
  const closeToast = useCallback(() => setToast(null), [])

  const maxSeats = maxBookableSeats(trip)
  const chosenSeats = Math.min(Math.max(seats, 1), Math.max(maxSeats, 1))

  const booking = useMutation({
    mutationFn: () => bookSeats(trip.id, chosenSeats),
    // The seats left changed: refresh this trip and the search results; the booking is now in the cart
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: tripKeys.all })
      void queryClient.invalidateQueries({ queryKey: cartKeys.all })
    },
  })
  const canBook = trip.bookable && maxSeats > 0 && !booking.data
  const book = () => booking.mutate()

  return (
    <>
      <header className="mt-6">
        <p className="text-xs font-semibold tracking-widest text-gray-500 uppercase">
          {vehicleLabel(trip.vehicleType)} · {trip.departurePoint}
        </p>
        <h1 className="mt-1 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">{trip.title}</h1>
      </header>

      <div className="mt-8 grid gap-8 md:grid-cols-12 md:items-start md:gap-10">
        <div className="md:col-span-7">
          <TripImage vehicleType={trip.vehicleType} large />
          <AboutTrip trip={trip} />
          <TripRouteSection route={trip.route} title={trip.title} />
        </div>

        <aside aria-label="Book this trip" className="md:sticky md:top-8 md:col-span-5">
          {booking.data ? (
            <BookingConfirmation booking={booking.data} />
          ) : (
            <BookingPanel
              trip={trip}
              seats={chosenSeats}
              maxSeats={maxSeats}
              onSeatsChange={setSeats}
              onNotice={notify}
              canBook={canBook}
              booking={booking.isPending}
              error={booking.error}
              onBook={book}
            />
          )}
          {trip.bookable && !booking.data && <AddToItinerary trip={trip} seats={chosenSeats} />}
        </aside>
      </div>

      {toast && <Toast key={toast.id} message={toast.message} onClose={closeToast} />}
      {canBook && <MobileBookingBar trip={trip} seats={chosenSeats} booking={booking.isPending} onBook={book} />}
    </>
  )
}
