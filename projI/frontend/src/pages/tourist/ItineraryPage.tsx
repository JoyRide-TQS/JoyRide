import { Fragment, useState } from 'react'
import { AddTripCard } from '../../components/tourist/itinerary/AddTripCard'
import { ItineraryBooked } from '../../components/tourist/itinerary/ItineraryBooked'
import { ItinerarySummary } from '../../components/tourist/itinerary/ItinerarySummary'
import { ItineraryTripCard } from '../../components/tourist/itinerary/ItineraryTripCard'
import { TripGap } from '../../components/tourist/itinerary/TripGap'
import { useItineraryActions } from '../../components/tourist/itinerary/useItineraryActions'
import { useItineraryDraft } from '../../components/tourist/itinerary/useItineraryDraft'
import { Toast } from '../../components/tourist/Toast'
import { apiErrorMessage } from '../../services/ApiError'
import { minutesBetween } from '../../utils/itinerary'

/**
 * "Make your itinerary" (SCRUM-60): on the left the group's seats, first and last day, cost and the button to book
 * every trip at once (BR14); on the right the trips, in chronological order, and a card to add another one from the
 * search. Before the first trip there is no draft yet: the seats are kept here and the draft is started with them.
 */
export function ItineraryPage() {
  const draft = useItineraryDraft()
  const [seatsBeforeDraft, setSeatsBeforeDraft] = useState(1)
  const current = draft.data ?? null
  const { changeSeats, remove, discard, addTrip, book, booked, startNew, toast, closeToast } = useItineraryActions(
    current,
    seatsBeforeDraft,
  )

  function setSeats(seats: number) {
    if (current) {
      changeSeats.mutate(seats)
    } else {
      setSeatsBeforeDraft(seats)
    }
  }

  return (
    <div className="mx-auto max-w-[100rem] px-6 py-10 lg:px-16">
      <div className="grid gap-10 md:grid-cols-12 md:items-start">
        <aside aria-label="Your itinerary" className="md:sticky md:top-8 md:col-span-4 xl:col-span-3">
          <h1 className="text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">Make your itinerary</h1>
          <p className="mt-2 mb-8 text-gray-600">Combine trips from one or several companies and book them together.</p>
          {!booked && (
            <ItinerarySummary
              draft={current}
              seats={current?.seats ?? seatsBeforeDraft}
              onSeatsChange={setSeats}
              savingSeats={changeSeats.isPending}
              onBook={() => book.mutate()}
              booking={book.isPending}
              bookError={book.error}
              onDiscard={() => discard.mutate()}
              discarding={discard.isPending}
            />
          )}
        </aside>

        <section aria-label="Trips of your itinerary" className="md:col-span-8 xl:col-span-9">
          {booked && <ItineraryBooked itinerary={booked} onStartNew={startNew} />}
          {!booked && draft.isPending && <div className="h-44 bg-gray-200 motion-safe:animate-pulse" />}
          {!booked && draft.isError && (
            <p role="alert" className="border border-red-300 bg-red-50 px-6 py-5 text-red-800">
              {apiErrorMessage(draft.error, 'Could not load your itinerary.')}
            </p>
          )}
          {!booked && draft.isSuccess && (
            <ol>
              {current?.trips.map((trip, index, trips) => (
                <Fragment key={trip.tripId}>
                  <li>
                    <ItineraryTripCard
                      trip={trip}
                      onRemove={() => remove.mutate(trip.tripId)}
                      removing={remove.isPending}
                    />
                  </li>
                  {index < trips.length - 1 && (
                    <li aria-hidden="true">
                      <TripGap minutes={minutesBetween(trip, trips[index + 1])} />
                    </li>
                  )}
                </Fragment>
              ))}
              <li className={current?.trips.length ? 'mt-8' : ''}>
                <AddTripCard
                  onClick={() => addTrip.mutate()}
                  pending={addTrip.isPending}
                  first={!current?.trips.length}
                />
              </li>
            </ol>
          )}
        </section>
      </div>

      {toast && <Toast key={toast.id} message={toast.message} onClose={closeToast} />}
    </div>
  )
}
