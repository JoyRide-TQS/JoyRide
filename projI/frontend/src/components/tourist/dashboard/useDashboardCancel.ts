import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useCallback, useState } from 'react'
import { apiErrorMessage } from '../../../services/ApiError'
import { cancelBooking, cancelItinerary } from '../../../services/cancellations'
import { dashboardKeys } from '../../../services/dashboard'
import { tripKeys } from '../../../services/trips'
import type { Cancellation } from '../../../types/cancellation'
import type { DashboardBooking } from '../../../types/dashboard'
import { formatPrice } from '../../../utils/tripFormat'

/**
 * What the tourist asked to cancel from the dashboard (SCRUM-68 AC4): a single trip, one trip of an itinerary (the
 * others are kept) or the whole itinerary.
 */
export type DashboardCancellation =
  | { kind: 'trip'; booking: DashboardBooking }
  | { kind: 'itinerary-trip'; booking: DashboardBooking; tripsInItinerary: number }
  | { kind: 'itinerary'; itineraryId: string; trips: DashboardBooking[] }

/**
 * Cancelling paid bookings from the dashboard (SCRUM-61 rules): "Cancel" asks first (`asking`), then the booking or
 * itinerary is cancelled and refunded by BR16. The cancelled trips leave the dashboard and their refund joins the
 * history, so the dashboard (and the trips' seats left) are loaded again. What was refunded, or why it was refused
 * (e.g. the trip started meanwhile), is `toast`.
 */
export function useDashboardCancel() {
  const queryClient = useQueryClient()
  const [asking, setAsking] = useState<DashboardCancellation | null>(null)
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const closeToast = useCallback(() => setToast(null), [])
  const say = (message: string) => setToast((previous) => ({ id: (previous?.id ?? 0) + 1, message }))

  const cancel = useMutation({
    mutationFn: (cancellation: DashboardCancellation) =>
      cancellation.kind === 'itinerary'
        ? cancelItinerary(cancellation.itineraryId)
        : cancelBooking(cancellation.booking.id),
    onSuccess: (result) => {
      setAsking(null)
      say(cancelledMessage(result))
    },
    onError: (error: Error) => {
      setAsking(null)
      say(apiErrorMessage(error, error.message))
    },
    // Whatever happened, show the dashboard (and the seats left) as they are now
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: dashboardKeys.all }),
        queryClient.invalidateQueries({ queryKey: tripKeys.all }),
      ]),
  })

  return {
    asking,
    ask: setAsking,
    dismiss: () => setAsking(null),
    confirm: () => asking && cancel.mutate(asking),
    cancelling: cancel.isPending,
    toast,
    closeToast,
  }
}

function cancelledMessage(result: Cancellation): string {
  const what = result.bookings.length === 1 ? 'Booking cancelled.' : `${result.bookings.length} bookings cancelled.`
  return result.totalRefund > 0
    ? `${what} ${formatPrice(result.totalRefund)} will be refunded to your payment method.`
    : `${what} No refund, as the trip leaves in less than 2 hours.`
}
