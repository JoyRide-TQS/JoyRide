package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.tripStatus;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleType;
import static ua.tqs.joyride.unit.support.TestEntities.withId;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.dto.operator.RouteStopDto;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.TripDetailsResponse;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse.CompanyOption;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse.DeparturePointOption;
import ua.tqs.joyride.dto.tourist.TripSearchFilters;
import ua.tqs.joyride.dto.tourist.TripSearchResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.operator.CompanyRow;
import ua.tqs.joyride.repository.operator.DeparturePointRow;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tripsearch.TripSearchRow;
import ua.tqs.joyride.service.operator.RulesOfUse;
import ua.tqs.joyride.service.tourist.TripSearchService;

@ExtendWith(MockitoExtension.class)
class TripSearchServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Mock
    private TripRepository trips;

    @Mock
    private HubRepository hubs;

    @Mock
    private CompanyRepository companies;

    @Mock
    private BookingRepository bookings;

    private TripSearchService service;

    /** The rules each company saved (SCRUM-70); the others have the defaults. */
    private final Map<UUID, RulesOfUse> savedRules = new HashMap<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
        service = new TripSearchService(trips, hubs, companies, bookings,
                companyId -> savedRules.getOrDefault(companyId, RulesOfUse.defaults()), clock);
    }

    @Nested
    class WhichTripsItAsksFor {

        /** Each company's booking cutoff is applied to the results (SCRUM-70), so the query starts now. */
        @Test
        void withoutFiltersAsksForEveryTripFromNow() {
            service.search(TripSearchFilters.none());

            verify(trips).searchAvailable(NOW, null, null, null, null, NOW);
        }

        /** A day in Lisbon goes from midnight to the next midnight, Portuguese time, whatever its length in UTC. */
        @ParameterizedTest(name = "{0} goes from {1} to {2}")
        @CsvSource({
            // winter (UTC+0)
            "2026-12-05, 2026-12-05T00:00:00Z, 2026-12-06T00:00:00Z",
            // summer (UTC+1)
            "2027-07-10, 2027-07-09T23:00:00Z, 2027-07-10T23:00:00Z",
            // clocks go forward: a 23-hour day
            "2027-03-28, 2027-03-28T00:00:00Z, 2027-03-28T23:00:00Z",
            // clocks go back: a 25-hour day
            "2027-10-31, 2027-10-30T23:00:00Z, 2027-11-01T00:00:00Z"
        })
        void aDateFilterAsksForTheWholeDayInPortugueseTime(LocalDate date, Instant startOfDay, Instant endOfDay) {
            service.search(new TripSearchFilters(date, null, null, null));

            verify(trips).searchAvailable(startOfDay, endOfDay, null, null, null, NOW);
        }

        @Test
        void todayStartsNowNotAtMidnight() {
            service.search(new TripSearchFilters(LocalDate.of(2026, 12, 1), null, null, null));

            verify(trips).searchAvailable(NOW, Instant.parse("2026-12-02T00:00:00Z"), null, null, null, NOW);
        }

        @Test
        void aPastDateFindsNothingWithoutSearching() {
            List<TripSearchResponse> found = service.search(new TripSearchFilters(LocalDate.of(2026, 11, 30), null,
                    null, null));

            assertThat(found).isEmpty();
            verifyNoInteractions(trips);
        }

        @Test
        void passesTheOtherFiltersOn() {
            UUID companyId = UUID.randomUUID();

            service.search(new TripSearchFilters(null, companyId, VehicleCategory.TUKTUK, "Hub Centro"));

            verify(trips).searchAvailable(NOW, null, companyId, VehicleCategory.TUKTUK, "Hub Centro", NOW);
        }

        @Test
        void ignoresSpacesAroundTheDeparturePoint() {
            service.search(new TripSearchFilters(null, null, null, "  Hub Centro  "));

            verify(trips).searchAvailable(NOW, null, null, null, "Hub Centro", NOW);
        }

        @Test
        void aBlankDeparturePointIsNoFilter() {
            service.search(new TripSearchFilters(null, null, null, "   "));

            verify(trips).searchAvailable(NOW, null, null, null, null, NOW);
        }
    }

    /** BR12 with each company's booking cutoff (SCRUM-70): 30 minutes unless the company saved another. */
    @Nested
    class BookingCutoff {

        @ParameterizedTest(name = "{0} before departure: offered {1}")
        @CsvSource({"PT29M59S, false", "PT30M, true", "PT2H, true"})
        void theDefaultCutoffIsThirtyMinutes(Duration toDeparture, boolean offered) {
            Trip trip = tripLeavingIn(toDeparture, companyWithId());
            found(new TripSearchRow(trip, 0));

            assertThat(service.search(TripSearchFilters.none())).hasSize(offered ? 1 : 0);
        }

        @Test
        void eachTripFollowsItsOwnCompanysCutoff() {
            Company strict = companyWithId();
            Company relaxed = companyWithId();
            savedRules.put(strict.getId(), withCutoff(Duration.ofMinutes(45)));
            Trip strictTrip = tripLeavingIn(Duration.ofMinutes(40), strict);
            Trip relaxedTrip = tripLeavingIn(Duration.ofMinutes(40), relaxed);
            found(new TripSearchRow(strictTrip, 0), new TripSearchRow(relaxedTrip, 0));

            assertThat(service.search(TripSearchFilters.none())).extracting(TripSearchResponse::id)
                    .containsExactly(relaxedTrip.getId());
        }

        @Test
        void aCompanyWithNoCutoffOffersTripsUntilTheyLeave() {
            Company company = companyWithId();
            savedRules.put(company.getId(), withCutoff(Duration.ZERO));
            found(new TripSearchRow(tripLeavingIn(Duration.ofMinutes(1), company), 0));

            assertThat(service.search(TripSearchFilters.none())).hasSize(1);
        }

        /** The trip's page says how long before the departure its company closes the bookings, and follows it. */
        @Test
        void theTripsPageGivesItsCompanysCutoff() {
            Company company = companyWithId();
            savedRules.put(company.getId(), withCutoff(Duration.ofMinutes(1)));
            Trip trip = tripLeavingIn(Duration.ofMinutes(5), company);
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            TripDetailsResponse details = service.getTrip(trip.getId());

            assertThat(details.bookingCutoffMinutes()).isEqualTo(1);
            assertThat(details.bookable()).isTrue();
        }

        @Test
        void theTripsPageGivesTheDefaultCutoffOfACompanyWithoutRules() {
            Trip trip = tripLeavingIn(Duration.ofMinutes(5), companyWithId());
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            TripDetailsResponse details = service.getTrip(trip.getId());

            assertThat(details.bookingCutoffMinutes()).isEqualTo(30);
            assertThat(details.paymentHoldMinutes()).isEqualTo(15);
            assertThat(details.bookable()).isFalse();
        }

        /** The trip's page says how long its company holds unpaid seats, before any booking exists (BR15, REV-07). */
        @Test
        void theTripsPageGivesItsCompanysTimeToPay() {
            Company company = companyWithId();
            RulesOfUse defaults = RulesOfUse.defaults();
            savedRules.put(company.getId(), new RulesOfUse(defaults.minTripDuration(), defaults.maxTripDuration(),
                    defaults.bookingCutoff(), Duration.ofMinutes(5), defaults.minEnergyLevel(),
                    defaults.turnaroundGap()));
            Trip trip = tripLeavingIn(Duration.ofHours(2), company);
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            TripDetailsResponse details = service.getTrip(trip.getId());

            assertThat(details.paymentHoldMinutes()).isEqualTo(5);
        }

        private Trip tripLeavingIn(Duration toDeparture, Company company) {
            Trip trip = trip("Synthetic trip", "Company A", "Hub Ria", VehicleCategory.TUKTUK, NOW.plus(toDeparture),
                    NOW.plus(toDeparture).plus(Duration.ofHours(1)), 10);
            trip.setCompany(company);
            return trip;
        }

        private static Company companyWithId() {
            Company company = withId(new Company());
            return company;
        }

        private static RulesOfUse withCutoff(Duration cutoff) {
            RulesOfUse defaults = RulesOfUse.defaults();
            return new RulesOfUse(defaults.minTripDuration(), defaults.maxTripDuration(), cutoff,
                    defaults.paymentHold(), defaults.minEnergyLevel(), defaults.turnaroundGap());
        }
    }

    @Nested
    class WhatItReturns {

        @Test
        void eachResultShowsTheTripDetails() {
            Trip trip = trip("Ria by boat", "Company A", "Hub Ria", VehicleCategory.MOLICEIRO,
                    Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-01T11:30:00Z"), 20);
            found(new TripSearchRow(trip, 5));

            List<TripSearchResponse> results = service.search(TripSearchFilters.none());

            assertThat(results).singleElement().satisfies(result -> {
                assertThat(result.id()).isEqualTo(trip.getId());
                assertThat(result.title()).isEqualTo("Ria by boat");
                assertThat(result.companyName()).isEqualTo("Company A");
                assertThat(result.vehicleType()).isEqualTo(VehicleCategory.MOLICEIRO);
                assertThat(result.departurePoint()).isEqualTo("Hub Ria");
                assertThat(result.startTime()).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"));
                assertThat(result.durationMinutes()).isEqualTo(90);
                assertThat(result.price()).isEqualByComparingTo("15.00");
                assertThat(result.seatsLeft()).isEqualTo(15);
                assertThat(result.full()).isFalse();
            });
        }

        /** Seats left are the capacity minus the booked seats, never below 0; a trip with none left is full (AC3). */
        @ParameterizedTest(name = "capacity {0}, {1} booked: {2} left, full {3}")
        @CsvSource({
            "20,  0, 20, false",
            "20, 19,  1, false",
            "20, 20,  0, true",
            "20, 23,  0, true"
        })
        void countsTheSeatsLeft(int capacity, long booked, int seatsLeft, boolean full) {
            found(new TripSearchRow(anyTripWithCapacity(capacity), booked));

            TripSearchResponse result = service.search(TripSearchFilters.none()).get(0);

            assertThat(result.seatsLeft()).isEqualTo(seatsLeft);
            assertThat(result.full()).isEqualTo(full);
        }

        @Test
        void keepsTheOrderOfTheRepository() {
            Trip first = anyTripWithCapacity(10);
            Trip second = anyTripWithCapacity(10);
            found(new TripSearchRow(first, 0), new TripSearchRow(second, 0));

            List<TripSearchResponse> results = service.search(TripSearchFilters.none());

            assertThat(results).extracting(TripSearchResponse::id).containsExactly(first.getId(), second.getId());
        }

        /** AC2: no trips is a normal answer, not an error. */
        @Test
        void noTripsFoundIsAnEmptyList() {
            found();

            assertThat(service.search(TripSearchFilters.none())).isEmpty();
        }
    }

    /**
     * The choices of the filters: every departure point, company and vehicle type on the platform, even without trips
     * at the moment (choosing one then finds no trips, AC2).
     */
    @Nested
    class FilterOptions {

        /** The search matches hubs by name, ignoring case, so hubs with the same name are one choice. */
        @Test
        void hubsWithTheSameNameAreOneDeparturePointWithAllTheirAddresses() {
            when(hubs.findDeparturePointsOfActiveCompanies()).thenReturn(List.of(
                    new DeparturePointRow("Hub Centro", "Praça do Peixe, Aveiro"),
                    new DeparturePointRow("hub centro", "Rua João Mendonça, Aveiro"),
                    new DeparturePointRow("Hub Ria", "Canal Central, Aveiro")));

            TripFilterOptionsResponse options = service.filterOptions();

            assertThat(options.departurePoints()).containsExactly(
                    new DeparturePointOption("Hub Centro", List.of("Praça do Peixe, Aveiro", "Rua João Mendonça, Aveiro")),
                    new DeparturePointOption("Hub Ria", List.of("Canal Central, Aveiro")));
        }

        @Test
        void leavesOutMissingAndRepeatedAddresses() {
            when(hubs.findDeparturePointsOfActiveCompanies()).thenReturn(List.of(
                    new DeparturePointRow("Hub Ria", null),
                    new DeparturePointRow("Hub Ria", "   "),
                    new DeparturePointRow("Hub Ria", "Canal Central, Aveiro"),
                    new DeparturePointRow("HUB RIA", "Canal Central, Aveiro")));

            assertThat(service.filterOptions().departurePoints())
                    .containsExactly(new DeparturePointOption("Hub Ria", List.of("Canal Central, Aveiro")));
        }

        @Test
        void listsTheCompaniesInTheRepositorysOrder() {
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            when(companies.findActiveCompanies()).thenReturn(List.of(
                    new CompanyRow(first, "Company A"), new CompanyRow(second, "Company B")));

            assertThat(service.filterOptions().companies()).containsExactly(
                    new CompanyOption(first, "Company A"), new CompanyOption(second, "Company B"));
        }

        /** Every vehicle type of the platform, in the order of VehicleCategory: a new type appears without UI changes. */
        @Test
        void listsEveryVehicleType() {
            assertThat(service.filterOptions().vehicleTypes()).containsExactly(VehicleCategory.values());
        }

        @Test
        void withoutHubsOrCompaniesTheirListsAreEmpty() {
            TripFilterOptionsResponse options = service.filterOptions();

            assertThat(options.departurePoints()).isEmpty();
            assertThat(options.companies()).isEmpty();
        }
    }

    /** The booking page of one trip (SCRUM-59). */
    @Nested
    class OneTrip {

        /** Seats left count the bookings that hold seats (BR11, BR15); the limit per person is the vehicle's (BR33). */
        @Test
        void showsTheTripWithItsSeatsLeftAndTheLimitPerPerson() {
            Trip trip = anyTripWithCapacity(4);
            trip.getHub().setAddress("Canal Central, Aveiro");
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));
            when(bookings.seatsHeldOnTrip(trip.getId(), NOW)).thenReturn(3);

            TripDetailsResponse details = service.getTrip(trip.getId());

            assertThat(details.title()).isEqualTo("Synthetic trip");
            assertThat(details.departurePoint()).isEqualTo("Hub Ria");
            assertThat(details.departureAddress()).isEqualTo("Canal Central, Aveiro");
            assertThat(details.endTime()).isEqualTo(Instant.parse("2026-12-02T11:00:00Z"));
            assertThat(details.durationMinutes()).isEqualTo(60);
            assertThat(details.seatsLeft()).isEqualTo(1);
            assertThat(details.full()).isFalse();
            assertThat(details.maxSeatsPerPerson()).isEqualTo(4);
            assertThat(details.bookable()).isTrue();
            assertThat(details.route()).isEmpty();
        }

        /** The tourist sees the trip's route, its stops in order, as the operator drew it. */
        @Test
        void showsTheRouteOfTheTrip() {
            Trip trip = anyTripWithCapacity(4);
            trip.setRoute("""
                    {"stops": [{"name": "Canal Central", "lat": 40.641100, "lon": -8.653600},
                        {"name": "Costa Nova", "lat": 40.612500, "lon": -8.749200}]}""");
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            TripDetailsResponse details = service.getTrip(trip.getId());

            assertThat(details.route()).containsExactly(
                    new RouteStopDto("Canal Central", new BigDecimal("40.641100"), new BigDecimal("-8.653600")),
                    new RouteStopDto("Costa Nova", new BigDecimal("40.612500"), new BigDecimal("-8.749200")));
        }

        /** SCRUM-54 AC9: a trip without a vehicle or a driver is not offered to tourists, not even by its id. */
        @Test
        void aTripWithoutADriverIsNotFound() {
            Trip trip = anyTripWithCapacity(4);
            trip.setDriver(null);
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            assertThatThrownBy(() -> service.getTrip(trip.getId())).isInstanceOf(ResourceNotFoundException.class);
        }

        /** SCRUM-54 AC9. */
        @Test
        void aTripWithoutAVehicleIsNotFound() {
            Trip trip = anyTripWithCapacity(4);
            trip.setVehicle(null);
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            assertThatThrownBy(() -> service.getTrip(trip.getId())).isInstanceOf(ResourceNotFoundException.class);
        }

        /** BR12: the page is still shown, but says the trip can no longer be booked. */
        @ParameterizedTest
        @CsvSource({"PT29M59S, SCHEDULED, false", "PT30M, SCHEDULED, true", "PT2H, CANCELLED, false"})
        void saysWhetherTheTripCanStillBeBooked(Duration toDeparture, TripState state, boolean bookable) {
            Trip trip = trip("Synthetic trip", "Company A", "Hub Ria", VehicleCategory.MOLICEIRO,
                    NOW.plus(toDeparture), NOW.plus(toDeparture).plus(Duration.ofHours(1)), 10);
            trip.setStatus(tripStatus(state));
            when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));

            assertThat(service.getTrip(trip.getId()).bookable()).isEqualTo(bookable);
        }

        @Test
        void unknownTripIsNotFound() {
            UUID unknown = UUID.randomUUID();

            assertThatThrownBy(() -> service.getTrip(unknown)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    // ----- Helpers -----

    private void found(TripSearchRow... rows) {
        when(trips.searchAvailable(any(), any(), any(), any(), any(), any())).thenReturn(List.of(rows));
    }

    private static Trip anyTripWithCapacity(int capacity) {
        return trip("Synthetic trip", "Company A", "Hub Ria", VehicleCategory.TUKTUK,
                Instant.parse("2026-12-02T10:00:00Z"), Instant.parse("2026-12-02T11:00:00Z"), capacity);
    }

    private static Trip trip(String title, String companyName, String hubName, VehicleCategory category,
            Instant start, Instant end, int capacity) {
        Company company = new Company();
        company.setName(companyName);
        Hub hub = new Hub();
        hub.setName(hubName);
        VehicleType type = vehicleType(category);
        Vehicle vehicle = new Vehicle();
        vehicle.setType(type);

        Trip trip = withId(new Trip());
        trip.setTitle(title);
        trip.setCompany(company);
        trip.setHub(hub);
        trip.setVehicle(vehicle);
        trip.setDriver(new Driver());
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        trip.setPrice(new BigDecimal("15.00"));
        trip.setCapacity(capacity);
        TripStatus scheduled = tripStatus(TripState.SCHEDULED);
        trip.setStatus(scheduled);
        return trip;
    }
}
