import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useCallback, useState } from 'react'
import { apiErrorMessage } from '../../../services/ApiError'
import { cartKeys } from '../../../services/cart'
import { cancelBooking, cancelItinerary } from '../../../services/cancellations'
import { tripKeys } from '../../../services/trips'
import type { BookingDetails } from '../../../types/booking'

/**
 * What the tourist asked to take out of the cart (SCRUM-61): a single trip, one trip of an itinerary (the others stay
 * and are still paid together) or the whole itinerary.
 */
export type CartRemoval =
  | { kind: 'trip'; booking: BookingDetails }
  | { kind: 'itinerary-trip'; booking: BookingDetails; tripsInItinerary: number }
  | { kind: 'itinerary'; itineraryId: string; trips: BookingDetails[] }

/**
 * Taking items out of the cart (SCRUM-61): × asks first (`asking`), then the booking or itinerary is cancelled. Nothing
 * was paid, so nothing is refunded; the seats are released, so the cart and the trips' seats left are loaded again. A
 * refusal (e.g. the trip already started) is `toast`.
 */
export function useCartRemoval() {
  const queryClient = useQueryClient()
  const [asking, setAsking] = useState<CartRemoval | null>(null)
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const closeToast = useCallback(() => setToast(null), [])

  const cancel = useMutation({
    mutationFn: (removal: CartRemoval) =>
      removal.kind === 'itinerary' ? cancelItinerary(removal.itineraryId) : cancelBooking(removal.booking.id),
    onSuccess: () => setAsking(null),
    onError: (error: Error) => {
      setAsking(null)
      setToast((previous) => ({ id: (previous?.id ?? 0) + 1, message: apiErrorMessage(error, error.message) }))
    },
    // Whatever happened, show the cart (and the seats left) as they are now
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: cartKeys.all }),
        queryClient.invalidateQueries({ queryKey: tripKeys.all }),
      ]),
  })

  return {
    asking,
    ask: setAsking,
    dismiss: () => setAsking(null),
    confirm: () => asking && cancel.mutate(asking),
    removing: cancel.isPending,
    toast,
    closeToast,
  }
}
