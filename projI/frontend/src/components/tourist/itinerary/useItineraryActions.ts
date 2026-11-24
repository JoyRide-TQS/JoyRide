import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { useCallback, useState } from 'react'
import { apiErrorMessage } from '../../../services/ApiError'
import {
  bookItinerary,
  changeItinerarySeats,
  discardItinerary,
  itineraryKeys,
  removeItineraryTrip,
  startItinerary,
} from '../../../services/itineraries'
import { cartKeys } from '../../../services/cart'
import { tripKeys } from '../../../services/trips'
import type { Itinerary } from '../../../types/itinerary'

/**
 * What the tourist does on the itinerary page (SCRUM-60): change the seats, remove a trip, discard the itinerary, open
 * the search to add a trip, and book everything (BR14). Each answer replaces the draft in the cache; a refusal (the
 * API's reason) is `toast`, except for booking, whose reason is `book.error`, shown beside the button.
 */
export function useItineraryActions(draft: Itinerary | null, seatsBeforeDraft: number) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [booked, setBooked] = useState<Itinerary | null>(null)
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const closeToast = useCallback(() => setToast(null), [])

  const setDraft = (itinerary: Itinerary | null) => queryClient.setQueryData(itineraryKeys.draft, itinerary)
  const notifyError = (error: Error) =>
    setToast((previous) => ({ id: (previous?.id ?? 0) + 1, message: apiErrorMessage(error, error.message) }))

  const changeSeats = useMutation({ mutationFn: changeItinerarySeats, onSuccess: setDraft, onError: notifyError })
  const remove = useMutation({ mutationFn: removeItineraryTrip, onSuccess: setDraft, onError: notifyError })
  const discard = useMutation({
    mutationFn: discardItinerary,
    onSuccess: () => setDraft(null),
    onError: notifyError,
  })
  const addTrip = useMutation({
    // The search is where trips are chosen; the draft is started first, with the seats chosen on the page
    mutationFn: async () => draft ?? startItinerary(seatsBeforeDraft),
    onSuccess: (itinerary) => {
      setDraft(itinerary)
      void navigate({ to: '/tourist', search: { adding: true } })
    },
    onError: notifyError,
  })
  const book = useMutation({
    mutationFn: bookItinerary,
    onSuccess: (itinerary) => {
      setBooked(itinerary)
      setDraft(null)
      // Seats left changed on every trip, and the itinerary is now in the cart
      void queryClient.invalidateQueries({ queryKey: tripKeys.all })
      void queryClient.invalidateQueries({ queryKey: cartKeys.all })
    },
    // The reason is shown beside the button; the trips' availability may have changed
    onError: () => queryClient.invalidateQueries({ queryKey: itineraryKeys.draft }),
  })

  /** Back to building: forgets the booked itinerary shown after booking. */
  function startNew() {
    setBooked(null)
    book.reset()
  }

  return { changeSeats, remove, discard, addTrip, book, booked, startNew, toast, closeToast }
}
