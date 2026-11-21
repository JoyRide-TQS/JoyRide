package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.CompanyRow;
import ua.tqs.joyride.repository.DeparturePointRow;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripSearchRow;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;

/**
 * The trip search query (SCRUM-58) on PostgreSQL: which trips it finds (BR12 cutoff, day window, filters), in which
 * order, and how many seats their active bookings take. The service decides the instants it is called with
 * (TripSearchServiceTest); here they are given.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class TripSearchRepositoryIT {

    /** BR12 cutoff the service would pass: now + 30 minutes. */
    private static final Instant CUTOFF = Instant.parse("2026-12-01T09:30:00Z");
    /** A day window, as the service builds it for 2 December 2026 (winter, UTC+0). */
    private static final Instant DAY_START = Instant.parse("2026-12-02T00:00:00Z");
    private static final Instant DAY_END = Instant.parse("2026-12-03T00:00:00Z");

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private TestEntityManager em;

    private Company companyA;
    private Company companyB;

    @BeforeEach
    void setUp() {
        companyA = em.persist(namedCompany("Company A"));
        companyB = em.persist(namedCompany("Company B"));
    }

    // ----- BR12: only trips that can still be booked -----

    /** BR12 boundary: a trip exactly 30 minutes from departure is still offered; one second less is not. */
    @Test
    void findsTripsFromTheCutoffOnIncludingIt() {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, CUTOFF.minusSeconds(1));
        Trip atCutoff = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, CUTOFF);
        Trip afterCutoff = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, CUTOFF.plusSeconds(1));

        assertThat(search(CUTOFF, null, null, null, null)).containsExactly(atCutoff, afterCutoff);
    }

    @ParameterizedTest
    @EnumSource(value = TripState.class, names = {"CANCELLED", "IN_PROGRESS", "COMPLETED"})
    void doesNotFindCancelledOrStartedTrips(TripState state) {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, CUTOFF.plusSeconds(3600));
        trip.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        flushAndClear();

        assertThat(search(CUTOFF, null, null, null, null)).isEmpty();
    }

    /** A trip with an actual start has started, even if its status was not updated yet. */
    @Test
    void doesNotFindAScheduledTripThatAlreadyStarted() {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, CUTOFF.plusSeconds(3600));
        trip.setActualStart(CUTOFF.minusSeconds(60));
        flushAndClear();

        assertThat(search(CUTOFF, null, null, null, null)).isEmpty();
    }

    // ----- Filters -----

    @Test
    void aDayWindowIncludesItsStartAndExcludesItsEnd() {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START.minusSeconds(1));
        Trip atMidnight = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        Trip lastSecond = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_END.minusSeconds(1));
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_END);

        assertThat(search(DAY_START, DAY_END, null, null, null)).containsExactly(atMidnight, lastSecond);
    }

    @Test
    void filtersByCompany() {
        Trip ofA = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        trip(companyB, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);

        assertThat(search(CUTOFF, null, companyA.getId(), null, null)).containsExactly(ofA);
    }

    @Test
    void anUnknownCompanyFindsNothing() {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);

        assertThat(search(CUTOFF, null, UUID.randomUUID(), null, null)).isEmpty();
    }

    @Test
    void filtersByVehicleType() {
        Trip tuktuk = trip(companyA, "Hub Ria", VehicleCategory.TUKTUK, DAY_START);
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);

        assertThat(search(CUTOFF, null, null, VehicleCategory.TUKTUK, null)).containsExactly(tuktuk);
    }

    /** Hubs belong to one company, so the departure point is matched by name, across companies. */
    @ParameterizedTest
    @ValueSource(strings = {"Hub Centro", "hub centro", "HUB CENTRO"})
    void filtersByDeparturePointNameIgnoringCase(String departurePoint) {
        Trip ofA = trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_START);
        Trip ofB = trip(companyB, "Hub Centro", VehicleCategory.TOURIST_TRAIN, DAY_START.plusSeconds(60));
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);

        assertThat(search(CUTOFF, null, null, null, departurePoint)).containsExactly(ofA, ofB);
    }

    @Test
    void theDeparturePointMustMatchTheWholeName() {
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_START);

        assertThat(search(CUTOFF, null, null, null, "Centro")).isEmpty();
    }

    @Test
    void combinesTheFilters() {
        Trip match = trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_START);
        trip(companyB, "Hub Centro", VehicleCategory.TUKTUK, DAY_START);
        trip(companyA, "Hub Ria", VehicleCategory.TUKTUK, DAY_START);
        trip(companyA, "Hub Centro", VehicleCategory.MOLICEIRO, DAY_START);
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_END);

        assertThat(search(DAY_START, DAY_END, companyA.getId(), VehicleCategory.TUKTUK, "Hub Centro"))
                .containsExactly(match);
    }

    // ----- Results -----

    @Test
    void listsTheSoonestTripsFirst() {
        Trip later = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_END);
        Trip sooner = trip(companyB, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);

        assertThat(search(CUTOFF, null, null, null, null)).containsExactly(sooner, later);
    }

    /** Only bookings that hold seats count: pending payment and confirmed; cancelled and expired ones do not. */
    @Test
    void countsTheSeatsOfActiveBookingsOnly() {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        booking(trip, 2, BookingState.PENDING_PAYMENT);
        booking(trip, 3, BookingState.CONFIRMED);
        booking(trip, 4, BookingState.CANCELLED);
        booking(trip, 5, BookingState.EXPIRED);
        flushAndClear();

        assertThat(trips.searchAvailable(CUTOFF, null, null, null, null))
                .singleElement().extracting(TripSearchRow::bookedSeats).isEqualTo(5L);
    }

    @Test
    void aTripWithoutBookingsHasNoBookedSeats() {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);

        assertThat(trips.searchAvailable(CUTOFF, null, null, null, null))
                .singleElement().extracting(TripSearchRow::bookedSeats).isEqualTo(0L);
    }

    /** AC3: full trips are still listed (the service marks them as full). */
    @Test
    void stillFindsFullTrips() {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        booking(trip, trip.getCapacity(), BookingState.CONFIRMED);
        flushAndClear();

        assertThat(trips.searchAvailable(CUTOFF, null, null, null, null))
                .singleElement().satisfies(row -> {
                    assertThat(row.trip().getId()).isEqualTo(trip.getId());
                    assertThat(row.bookedSeats()).isEqualTo(trip.getCapacity().longValue());
                });
    }

    // ----- Filter options: departure points and companies of the trips that can still be booked -----

    @Test
    void departurePointsComeOnlyFromTripsThatCanStillBeBookedWithoutRepetitionsByName() {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_START);
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_END);
        trip(companyB, "Hub Centro", VehicleCategory.TOURIST_TRAIN, DAY_START);
        trip(companyB, "Hub Cancelled", VehicleCategory.TUKTUK, DAY_START)
                .setStatus(tripStatuses.findByStatus(TripState.CANCELLED).orElseThrow());
        trip(companyB, "Hub Started", VehicleCategory.TUKTUK, DAY_START).setActualStart(CUTOFF.minusSeconds(60));
        trip(companyB, "Hub Too Soon", VehicleCategory.TUKTUK, CUTOFF.minusSeconds(1));
        flushAndClear();

        // TestData gives every hub the same address, so both "Hub Centro" hubs are one row
        assertThat(trips.findDeparturePointsOfAvailableTrips(CUTOFF)).containsExactly(
                new DeparturePointRow("Hub Centro", "1 Test Street"),
                new DeparturePointRow("Hub Ria", "1 Test Street"));
    }

    @Test
    void companiesComeOnlyFromTripsThatCanStillBeBookedWithoutRepetitionsByName() {
        Company onlyCancelled = em.persist(namedCompany("Company C"));
        em.persist(namedCompany("Company D")); // no trips at all
        trip(companyB, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START);
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, DAY_END);
        trip(onlyCancelled, "Hub Ria", VehicleCategory.MOLICEIRO, DAY_START)
                .setStatus(tripStatuses.findByStatus(TripState.CANCELLED).orElseThrow());
        flushAndClear();

        assertThat(trips.findCompaniesOfAvailableTrips(CUTOFF)).containsExactly(
                new CompanyRow(companyA.getId(), "Company A"),
                new CompanyRow(companyB.getId(), "Company B"));
    }

    // ----- Helpers -----

    /** The trips found, in order. */
    private List<Trip> search(Instant notBefore, Instant before, UUID companyId, VehicleCategory vehicleType,
            String departurePoint) {
        flushAndClear();
        return trips.searchAvailable(notBefore, before, companyId, vehicleType, departurePoint).stream()
                .map(TripSearchRow::trip)
                .toList();
    }

    /** A scheduled trip of one hour; the hub is created once per company and name. */
    private Trip trip(Company company, String hubName, VehicleCategory category, Instant start) {
        Hub hub = em.getEntityManager()
                .createQuery("select h from Hub h where h.company = :company and h.name = :name", Hub.class)
                .setParameter("company", company)
                .setParameter("name", hubName)
                .getResultStream()
                .findFirst()
                .orElseGet(() -> {
                    Hub created = TestData.hub(company, null);
                    created.setName(hubName);
                    return em.persistAndFlush(created);
                });
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setType(vehicleTypes.findByType(category).orElseThrow());
        em.persist(vehicle);

        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(start.plusSeconds(3600));
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return em.persist(trip);
    }

    private void booking(Trip trip, int seats, BookingState state) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setSeats(seats);
        booking.setPrice(trip.getPrice());
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        em.persist(booking);
    }

    private static Company namedCompany(String name) {
        Company company = TestData.company();
        company.setName(name);
        return company;
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
