package ua.tqs.joyride.integration.api.tourist;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of tourist trip search and filter options (SCRUM-58): {@code GET /api/v1/trips},
 * {@code GET /api/v1/trips/{id}} and {@code GET /api/v1/trips/filter-options}. Query edge cases are covered in
 * {@code TripSearchRepositoryIT}; here we verify HTTP contract, combined filters, validation and security.
 */
@ApiIntegrationTest
@Transactional
class TripSearchControllerIT {

    private static final String TRIPS = "/api/v1/trips";
    private static final String FILTER_OPTIONS = "/api/v1/trips/filter-options";
    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    private Company companyA;
    private Company companyB;
    private Jwt tourist;

    @BeforeEach
    void setUp() {
        companyA = companies.save(namedCompany("Company A"));
        companyB = companies.save(namedCompany("Company B"));
        tourist = fixtures.tokenFor(UUID.randomUUID().toString(), "TOURIST");
    }

    @Test
    void listsUpcomingTripsSoonestFirstAndShowsSingleTripDetails() throws Exception {
        Trip later = trip(companyB, "Hub Praia", VehicleCategory.TUKTUK, "2026-12-03T16:00:00Z", 4);
        booking(later, 4);
        Trip sooner = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);
        sooner.setTitle("Ria by boat");
        sooner.setScheduledEnd(Instant.parse("2026-12-01T11:30:00Z"));
        booking(sooner, 5);

        mvc.perform(fixtures.as(tourist, get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(sooner.getId().toString(), later.getId().toString())))
            .andExpect(jsonPath("$[0].title").value("Ria by boat"))
            .andExpect(jsonPath("$[0].durationMinutes").value(90))
            .andExpect(jsonPath("$[0].seatsLeft").value(15))
            .andExpect(jsonPath("$[0].full").value(false))
            .andExpect(jsonPath("$[1].seatsLeft").value(0))
            .andExpect(jsonPath("$[1].full").value(true));

        mvc.perform(fixtures.as(tourist, get(TRIPS + "/" + sooner.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.departureAddress").value("1 Test Street"))
            .andExpect(jsonPath("$.maxSeatsPerPerson").value(10))
            .andExpect(jsonPath("$.bookable").value(true))
            .andExpect(jsonPath("$.bookingCutoffMinutes").value(30))
            .andExpect(jsonPath("$.paymentHoldMinutes").value(15))
            .andExpect(jsonPath("$.route").isArray());

        mvc.perform(fixtures.as(tourist, get(TRIPS + "/" + UUID.randomUUID())))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void appliesCombinedFiltersAndReturnsEmptyListWhenNothingMatches() throws Exception {
        Trip match = trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-02T14:00:00Z", 4);
        trip(companyB, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-02T14:00:00Z", 4);
        trip(companyA, "Hub Centro", VehicleCategory.MOLICEIRO, "2026-12-02T14:00:00Z", 4);
        trip(companyA, "Hub Ria", VehicleCategory.TUKTUK, "2026-12-02T14:00:00Z", 4);

        mvc.perform(fixtures.as(tourist, get(TRIPS)
                .param("date", "2026-12-02")
                .param("companyId", companyA.getId().toString())
                .param("vehicleType", "TUKTUK")
                .param("departurePoint", "hub centro")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(match.getId().toString())));

        mvc.perform(fixtures.as(tourist, get(TRIPS).param("date", "2026-11-30")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void hidesCancelledWithinCutoffAndUnassignedTrips() throws Exception {
        Trip atCutoff = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T09:30:00Z", 20);
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T09:29:59Z", 20);
        Trip cancelled = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T12:00:00Z", 20);
        cancelled.setStatus(tripStatuses.findByStatus(TripState.CANCELLED).orElseThrow());
        Trip noDriver = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T13:00:00Z", 20);
        noDriver.setDriver(null);
        Trip noVehicle = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T14:00:00Z", 20);
        noVehicle.setVehicle(null);

        mvc.perform(fixtures.as(tourist, get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(atCutoff.getId().toString())));
        mvc.perform(fixtures.as(tourist, get(TRIPS + "/" + noDriver.getId()))).andExpect(status().isNotFound());
        mvc.perform(fixtures.as(tourist, get(TRIPS + "/" + noVehicle.getId()))).andExpect(status().isNotFound());
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
        "date, 2026-13-45",
        "vehicleType, SPACESHIP",
        "companyId, not-an-id"
    })
    void refusesMalformedFiltersWithClearMessage(String filter, String value) throws Exception {
        mvc.perform(fixtures.as(tourist, get(TRIPS).param(filter, value)))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", allOf(containsString(filter), containsString(value))));
    }

    @Test
    void validatesDeparturePointLengthAndListsFilterOptions() throws Exception {
        mvc.perform(fixtures.as(tourist, get(TRIPS).param("departurePoint", "x".repeat(256))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail", allOf(containsString("departurePoint"), containsString("255"))));
        mvc.perform(fixtures.as(tourist, get(TRIPS).param("departurePoint", "x".repeat(255))))
            .andExpect(status().isOk());

        hub(companyA, "Hub Centro");
        hub(companyB, "Hub Estação");
        Company deactivated = namedCompany("Company C");
        deactivated.setActive(false);
        hub(companies.save(deactivated), "Hub Closed");

        mvc.perform(fixtures.as(tourist, get(FILTER_OPTIONS)))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.departurePoints[*].name", contains("Hub Centro", "Hub Estação")))
            .andExpect(jsonPath("$.companies[*].name", contains("Company A", "Company B")))
            .andExpect(jsonPath("$.vehicleTypes", contains("MOLICEIRO", "TUKTUK", "KART", "TOURIST_TRAIN")));
    }

    @ParameterizedTest
    @ValueSource(strings = {TRIPS, FILTER_OPTIONS})
    void endpointsRequireTouristRole(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tokenFor(UUID.randomUUID().toString(), "OPERATOR"), get(path)))
            .andExpect(status().isForbidden());
        mvc.perform(fixtures.as(fixtures.tokenFor(UUID.randomUUID().toString(), "ADMIN"), get(path)))
            .andExpect(status().isForbidden());
    }

    private Trip trip(Company company, String hubName, VehicleCategory category, String start, int capacity) {
        Hub hub = hubs.findAll().stream()
            .filter(h -> h.getCompany().getId().equals(company.getId()) && h.getName().equals(hubName))
            .findFirst()
            .orElseGet(() -> {
                Hub created = TestData.hub(company, null);
                created.setName(hubName);
                return hubs.save(created);
            });
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setType(vehicleTypes.findByType(category).orElseThrow());
        vehicles.save(vehicle);

        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setDriver(drivers.save(TestData.driverWithUniqueLicence(company)));
        trip.setScheduledStart(Instant.parse(start));
        trip.setScheduledEnd(Instant.parse(start).plusSeconds(3600));
        trip.setCapacity(capacity);
        trip.setPrice(new BigDecimal("15.00"));
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(trip);
    }

    private void hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        hubs.save(hub);
    }

    private void booking(Trip trip, int seats) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setSeats(seats);
        booking.setPrice(trip.getPrice().multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(bookingStatuses.findByStatus(BookingState.CONFIRMED).orElseThrow());
        bookings.save(booking);
    }

    private static Company namedCompany(String name) {
        Company company = TestData.company();
        company.setName(name);
        return company;
    }
}
