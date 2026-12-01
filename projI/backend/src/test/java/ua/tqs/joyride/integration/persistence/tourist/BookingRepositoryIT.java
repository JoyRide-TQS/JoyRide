package ua.tqs.joyride.integration.persistence.tourist;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;

/**
 * Bookings in PostgreSQL, including the seat counts of SCRUM-59: a booking holds its seats while paid, or unpaid and
 * whose deadline to pay is not before now (BR15); BR11 counts every tourist's seats, BR33 one tourist's.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class BookingRepositoryIT {

    /** Now minus the 15 minutes to pay: unpaid bookings made at or after it still hold their seats. */
    private static final Instant UNPAID_SINCE = Instant.parse("2026-12-01T08:45:00Z");
    /** "Now" for the queries: a booking made at UNPAID_SINCE reaches its 15-minute deadline right now (SCRUM-70). */
    private static final Instant NOW = UNPAID_SINCE.plusSeconds(15 * 60);

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private TestEntityManager em;

    @Test
    void touristSharesTheIdOfItsUser() {
        User user = em.persist(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        tourists.saveAndFlush(tourist);
        em.clear();

        Tourist loaded = tourists.findById(user.getId()).orElseThrow();

        assertThat(loaded.getUserId()).isEqualTo(user.getId());
        assertThat(loaded.getUser().getExternalId()).isEqualTo(user.getExternalId());
    }

    @Test
    void savesAndLoadsABooking() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        em.persist(tourist);
        Company company = em.persist(TestData.company());
        Trip trip = em.persist(TestData.trip(company, null, null));

        Booking booking = new Booking();
        booking.setSeats(2);
        booking.setPrice(new BigDecimal("30.00"));
        booking.setCode("BK-TEST-0001");
        booking.setStatus(bookingStatuses.findByStatus(BookingState.CONFIRMED).orElseThrow());
        booking.setTourist(tourist);
        booking.setTrip(trip);
        booking.setCheckedInAt(TestData.at(55));
        bookings.saveAndFlush(booking);
        em.clear();

        Booking loaded = bookings.findById(booking.getId()).orElseThrow();

        assertThat(loaded.getSeats()).isEqualTo(2);
        assertThat(loaded.getPrice()).isEqualByComparingTo("30.00");
        assertThat(loaded.getCode()).isEqualTo("BK-TEST-0001");
        assertThat(loaded.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
        assertThat(loaded.getTourist().getUserId()).isEqualTo(tourist.getUserId());
        assertThat(loaded.getTrip().getId()).isEqualTo(trip.getId());
        assertThat(loaded.getCheckedInAt()).isEqualTo(TestData.at(55));
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

    // ----- Seats held (SCRUM-59) -----

    /** BR11, BR15: paid bookings and unpaid ones still within their time to pay, on this trip only. */
    @Test
    void countsTheSeatsHeldOnATrip() {
        Trip trip = trip();
        Tourist tourist = tourist();
        booking(trip, tourist, 3, BookingState.CONFIRMED, UNPAID_SINCE.minusSeconds(3600));
        booking(trip, tourist, 2, BookingState.PENDING_PAYMENT, UNPAID_SINCE);
        booking(trip, tourist, 4, BookingState.PENDING_PAYMENT, UNPAID_SINCE.minusSeconds(1));
        booking(trip, tourist, 5, BookingState.CANCELLED, UNPAID_SINCE);
        booking(trip, tourist, 6, BookingState.EXPIRED, UNPAID_SINCE);
        booking(trip(), tourist, 7, BookingState.CONFIRMED, UNPAID_SINCE);

        assertThat(bookings.seatsHeldOnTrip(trip.getId(), NOW)).isEqualTo(5);
    }

    @Test
    void aTripWithoutBookingsHoldsNoSeats() {
        assertThat(bookings.seatsHeldOnTrip(trip().getId(), NOW)).isZero();
    }

    /** BR33: only the seats this tourist holds on the trip count towards their limit. */
    @Test
    void countsTheSeatsOneTouristHoldsOnATrip() {
        Trip trip = trip();
        Tourist me = tourist();
        booking(trip, me, 2, BookingState.PENDING_PAYMENT, UNPAID_SINCE);
        booking(trip, me, 1, BookingState.CONFIRMED, UNPAID_SINCE);
        booking(trip, me, 4, BookingState.PENDING_PAYMENT, UNPAID_SINCE.minusSeconds(1));
        booking(trip, tourist(), 3, BookingState.CONFIRMED, UNPAID_SINCE);

        assertThat(bookings.seatsHeldOnTripByTourist(trip.getId(), me.getUserId(), NOW)).isEqualTo(3);
    }

    /** A tourist has at most one unpaid booking per trip; an overdue or paid one does not count. */
    @Test
    void findsAnUnpaidBookingStillWithinItsTimeToPay() {
        Trip trip = trip();
        Tourist withUnpaid = tourist();
        Tourist withOverdue = tourist();
        Tourist withPaid = tourist();
        booking(trip, withUnpaid, 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE);
        booking(trip, withOverdue, 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE.minusSeconds(1));
        booking(trip, withPaid, 1, BookingState.CONFIRMED, UNPAID_SINCE);

        assertThat(bookings.existsUnpaid(trip.getId(), withUnpaid.getUserId(), NOW)).isTrue();
        assertThat(bookings.existsUnpaid(trip.getId(), withOverdue.getUserId(), NOW)).isFalse();
        assertThat(bookings.existsUnpaid(trip.getId(), withPaid.getUserId(), NOW)).isFalse();
    }

    @Test
    void findsATouristsOwnBookingOnly() {
        Tourist owner = tourist();
        Booking booking = booking(trip(), owner, 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE);

        assertThat(bookings.findByIdAndTouristUserId(booking.getId(), owner.getUserId())).isPresent();
        assertThat(bookings.findByIdAndTouristUserId(booking.getId(), tourist().getUserId())).isEmpty();
    }

    /** BR15: only unpaid bookings made before the instant expire; paid and recent ones are untouched. */
    @Test
    void expiresUnpaidBookingsMadeBeforeAnInstant() {
        Trip trip = trip();
        Tourist tourist = tourist();
        Booking overdue = booking(trip, tourist, 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE.minusSeconds(1));
        Booking recent = booking(trip, tourist, 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE);
        Booking paid = booking(trip, tourist, 1, BookingState.CONFIRMED, UNPAID_SINCE.minusSeconds(3600));

        assertThat(bookings.expireUnpaidPastDeadline(NOW)).isEqualTo(1);

        assertThat(stateOf(overdue)).isEqualTo(BookingState.EXPIRED);
        assertThat(stateOf(recent)).isEqualTo(BookingState.PENDING_PAYMENT);
        assertThat(stateOf(paid)).isEqualTo(BookingState.CONFIRMED);
    }

    /** SCRUM-55: the bookings that a change or a cancellation of their trip concerns. */
    @Test
    void findsTheBookingsOfATripInSomeStates() {
        Trip trip = trip();
        Booking confirmed = booking(trip, tourist(), 2, BookingState.CONFIRMED, UNPAID_SINCE);
        Booking unpaid = booking(trip, tourist(), 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE);
        booking(trip, tourist(), 1, BookingState.EXPIRED, UNPAID_SINCE);
        booking(trip, tourist(), 1, BookingState.CANCELLED, UNPAID_SINCE);
        booking(trip(), tourist(), 2, BookingState.CONFIRMED, UNPAID_SINCE);
        em.clear();

        assertThat(bookings.findByTripIdAndStatusStatusIn(trip.getId(),
                List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED)))
                .extracting(Booking::getId)
                .containsExactlyInAnyOrder(confirmed.getId(), unpaid.getId());
    }

    /**
     * SCRUM-61: the same bookings, locked (an operator cancelling the trip and a tourist cancelling theirs happen one
     * after the other), in id order.
     */
    @Test
    void locksTheBookingsOfATripInSomeStatesInIdOrder() {
        Trip trip = trip();
        Booking confirmed = booking(trip, tourist(), 2, BookingState.CONFIRMED, UNPAID_SINCE);
        Booking unpaid = booking(trip, tourist(), 1, BookingState.PENDING_PAYMENT, UNPAID_SINCE);
        booking(trip, tourist(), 1, BookingState.CANCELLED, UNPAID_SINCE);
        booking(trip(), tourist(), 2, BookingState.CONFIRMED, UNPAID_SINCE);
        em.clear();

        assertThat(bookings.lockByTripIdAndStatusIn(trip.getId(),
                List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED)))
                .extracting(Booking::getId)
                // PostgreSQL orders UUIDs byte by byte, as their text does (Java's UUID.compareTo does not)
                .containsExactlyElementsOf(Stream.of(confirmed.getId(), unpaid.getId())
                        .sorted(Comparator.comparing(UUID::toString)).toList());
    }

    /** SCRUM-61: the itinerary a tourist's booking was booked with, to lock all its bookings before cancelling one. */
    @Test
    void tellsTheItineraryOfATouristsBooking() {
        Tourist tourist = tourist();
        Itinerary itinerary = new Itinerary();
        itinerary.setUser(tourist.getUser());
        itinerary.setStatus(ItineraryState.BOOKED);
        itinerary.setCreatedAt(UNPAID_SINCE);
        em.persist(itinerary);
        Booking ofTheItinerary = booking(trip(), tourist, 1, BookingState.CONFIRMED, UNPAID_SINCE);
        ofTheItinerary.setItinerary(itinerary);
        Booking single = booking(trip(), tourist, 1, BookingState.CONFIRMED, UNPAID_SINCE);
        em.flush();
        em.clear();

        assertThat(bookings.itineraryOf(ofTheItinerary.getId(), tourist.getUserId())).hasValue(itinerary.getId());
        assertThat(bookings.itineraryOf(single.getId(), tourist.getUserId())).isEmpty();
        assertThat(bookings.itineraryOf(ofTheItinerary.getId(), tourist().getUserId())).as("another tourist's")
                .isEmpty();
    }

    /** SCRUM-55 AC4: a booking whose trip was rescheduled can be cancelled with a full refund. */
    @Test
    void storesWhenTheTripOfABookingWasRescheduled() {
        Booking booking = booking(trip(), tourist(), 2, BookingState.CONFIRMED, UNPAID_SINCE);
        booking.setRescheduledAt(Instant.parse("2026-12-01T09:00:00Z"));
        em.flush();
        em.clear();

        assertThat(bookings.findById(booking.getId()).orElseThrow().getRescheduledAt())
                .isEqualTo(Instant.parse("2026-12-01T09:00:00Z"));
    }

    // ----- Helpers -----

    private Trip trip() {
        return em.persist(TestData.trip(em.persist(TestData.company()), null, null));
    }

    private Tourist tourist() {
        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user()));
        return em.persist(tourist);
    }

    private Booking booking(Trip trip, Tourist tourist, int seats, BookingState state, Instant madeAt) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setTourist(tourist);
        booking.setSeats(seats);
        booking.setPrice(trip.getPrice().multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(madeAt);
        Booking saved = em.persist(booking);
        em.flush();
        return saved;
    }

    private BookingState stateOf(Booking booking) {
        em.clear();
        return bookings.findById(booking.getId()).orElseThrow().getStatus().getStatus();
    }
}
