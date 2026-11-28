package ua.tqs.joyride.integration.persistence.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;

/**
 * Itineraries in PostgreSQL (SCRUM-60): their trips, from several companies, in the {@code itinerary_trip} table;
 * one draft per user, enforced by the database too; the bookings made with an itinerary point to it.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class ItineraryRepositoryIT {

    private static final Instant NINE = Instant.parse("2026-12-02T09:00:00Z");

    @Autowired
    private ItineraryRepository itineraries;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TestEntityManager em;

    private User tourist;
    private Trip canal;
    private Trip tuktuk;

    @BeforeEach
    void setUp() {
        tourist = em.persist(TestData.user());
        canal = trip(NINE);
        tuktuk = trip(NINE.plusSeconds(7200));
    }

    @Test
    void savesAnItineraryWithTripsFromSeveralCompanies() {
        Itinerary draft = itinerary(ItineraryState.DRAFT, 2, canal, tuktuk);
        em.clear();

        Itinerary loaded = itineraries.findByUserIdAndStatus(tourist.getId(), ItineraryState.DRAFT).orElseThrow();

        assertThat(loaded.getId()).isEqualTo(draft.getId());
        assertThat(loaded.getSeats()).isEqualTo(2);
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getTrips()).extracting(Trip::getId).containsExactlyInAnyOrder(canal.getId(), tuktuk.getId());
        assertThat(loaded.getTrips()).extracting(trip -> trip.getCompany().getId()).doesNotHaveDuplicates();
    }

    /** AC11: the database refuses a second draft too, e.g. when two requests start one at the same time. */
    @Test
    void aUserHasAtMostOneDraft() {
        itinerary(ItineraryState.DRAFT, 2);

        assertThatThrownBy(() -> itinerary(ItineraryState.DRAFT, 3))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** AC11: a new draft while a booked itinerary waits for payment. */
    @Test
    void aDraftCanExistBesideBookedItineraries() {
        itinerary(ItineraryState.BOOKED, 2, canal);
        itinerary(ItineraryState.BOOKED, 2, tuktuk);
        itinerary(ItineraryState.DRAFT, 3);

        assertThat(itineraries.existsByUserIdAndStatus(tourist.getId(), ItineraryState.DRAFT)).isTrue();
        assertThat(itineraries.findAll()).hasSize(3);
    }

    @Test
    void aTripIsInAnItineraryOnlyOnce() {
        Itinerary draft = itinerary(ItineraryState.DRAFT, 2, canal);
        draft.getTrips().add(canal);

        assertThatThrownBy(() -> itineraries.saveAndFlush(draft)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aTripCanBeInTheItinerariesOfSeveralTourists() {
        itinerary(ItineraryState.DRAFT, 2, canal);
        User other = em.persist(TestData.user());
        Itinerary theirs = new Itinerary();
        theirs.setUser(other);
        theirs.getTrips().add(canal);
        itineraries.saveAndFlush(theirs);

        assertThat(linksTo(canal)).isEqualTo(2);
    }

    @Test
    void anotherUsersItineraryIsNotFound() {
        Itinerary draft = itinerary(ItineraryState.DRAFT, 2);
        User other = em.persist(TestData.user());

        assertThat(itineraries.findByIdAndUserId(draft.getId(), tourist.getId())).isPresent();
        assertThat(itineraries.findByIdAndUserId(draft.getId(), other.getId())).isEmpty();
        assertThat(itineraries.findByUserIdAndStatus(other.getId(), ItineraryState.DRAFT)).isEmpty();
    }

    /** AC9: discarding the draft removes its links to the trips, not the trips. */
    @Test
    void deletingAnItineraryKeepsItsTrips() {
        Itinerary draft = itinerary(ItineraryState.DRAFT, 2, canal, tuktuk);

        itineraries.delete(draft);
        itineraries.flush();

        assertThat(linksTo(canal)).isZero();
        assertThat(em.find(Trip.class, canal.getId())).isNotNull();
    }

    /** BR14: the bookings made by booking an itinerary point to it. */
    @Test
    void aBookingKeepsTheItineraryItWasMadeWith() {
        Itinerary booked = itinerary(ItineraryState.BOOKED, 2, canal);
        Booking booking = new Booking();
        booking.setTrip(canal);
        booking.setSeats(2);
        booking.setPrice(new BigDecimal("30.00"));
        booking.setStatus(bookingStatuses.findByStatus(BookingState.PENDING_PAYMENT).orElseThrow());
        booking.setItinerary(booked);
        UUID id = bookings.saveAndFlush(booking).getId();
        em.clear();

        assertThat(bookings.findById(id).orElseThrow().getItinerary().getId()).isEqualTo(booked.getId());
    }

    // ----- Helpers -----

    private Itinerary itinerary(ItineraryState status, int seats, Trip... trips) {
        Itinerary itinerary = new Itinerary();
        itinerary.setUser(tourist);
        itinerary.setStatus(status);
        itinerary.setSeats(seats);
        itinerary.getTrips().addAll(List.of(trips));
        return itineraries.saveAndFlush(itinerary);
    }

    /** A one-hour trip of its own company. */
    private Trip trip(Instant start) {
        Trip trip = TestData.trip(em.persist(TestData.company()), null, null);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(start.plusSeconds(3600));
        return em.persist(trip);
    }

    private int linksTo(Trip trip) {
        Integer links = jdbc.queryForObject("select count(*) from itinerary_trip where trip_id = ?", Integer.class,
                trip.getId());
        return links == null ? 0 : links;
    }
}
