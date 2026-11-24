package ua.tqs.joyride.integration.api.tourist;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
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
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of the trip search (SCRUM-58): {@code GET /api/v1/trips}, for tourists. The whole chain runs (security with
 * Keycloak-shaped tokens, controller, service, PostgreSQL); only the token signature check is mocked and "now" is
 * fixed. Each test runs in a transaction that is rolled back, so the data never leaks into other tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, TripSearchControllerIT.FixedClock.class})
class TripSearchControllerIT {

    private static final String TRIPS = "/api/v1/trips";
    private static final String FILTER_OPTIONS = "/api/v1/trips/filter-options";
    private static final String PROBLEM_JSON = "application/problem+json";

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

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

    @BeforeEach
    void setUp() {
        companyA = companies.save(namedCompany("Company A"));
        companyB = companies.save(namedCompany("Company B"));
    }

    // ----- AC1: search with filters -----

    @Test
    void listsEachTripWithItsDetails() throws Exception {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);
        trip.setTitle("Ria by boat");
        trip.setScheduledEnd(Instant.parse("2026-12-01T11:30:00Z"));
        booking(trip, 5);

        mvc.perform(asTourist(get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].id").value(trip.getId().toString()))
            .andExpect(jsonPath("$[0].title").value("Ria by boat"))
            .andExpect(jsonPath("$[0].companyName").value("Company A"))
            .andExpect(jsonPath("$[0].vehicleType").value("MOLICEIRO"))
            .andExpect(jsonPath("$[0].departurePoint").value("Hub Ria"))
            .andExpect(jsonPath("$[0].startTime").value("2026-12-01T10:00:00Z"))
            .andExpect(jsonPath("$[0].durationMinutes").value(90))
            .andExpect(jsonPath("$[0].price").value(15.00))
            .andExpect(jsonPath("$[0].seatsLeft").value(15))
            .andExpect(jsonPath("$[0].full").value(false));
    }

    @Test
    void withoutFiltersListsEveryUpcomingTripSoonestFirst() throws Exception {
        Trip later = trip(companyB, "Hub Praia", VehicleCategory.TUKTUK, "2026-12-03T16:00:00Z", 4);
        Trip sooner = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);

        mvc.perform(asTourist(get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(sooner.getId().toString(), later.getId().toString())));
    }

    @Test
    void listsOnlyTheTripsMatchingEveryFilter() throws Exception {
        Trip match = trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-02T14:00:00Z", 4);
        trip(companyB, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-02T14:00:00Z", 4);
        trip(companyA, "Hub Centro", VehicleCategory.MOLICEIRO, "2026-12-02T14:00:00Z", 4);
        trip(companyA, "Hub Ria", VehicleCategory.TUKTUK, "2026-12-02T14:00:00Z", 4);
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-03T14:00:00Z", 4);

        mvc.perform(asTourist(get(TRIPS)
                .param("date", "2026-12-02")
                .param("companyId", companyA.getId().toString())
                .param("vehicleType", "TUKTUK")
                .param("departurePoint", "hub centro")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(match.getId().toString())));
    }

    // ----- AC2: no results -----

    @Test
    void noMatchingTripIsAnEmptyListNotAnError() throws Exception {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);

        mvc.perform(asTourist(get(TRIPS).param("vehicleType", "KART")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aPastDateIsAnEmptyListNotAnError() throws Exception {
        mvc.perform(asTourist(get(TRIPS).param("date", "2026-11-30")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    // ----- AC3: trips that cannot be booked (BR12) -----

    @Test
    void doesNotListCancelledTripsNorTripsLessThanThirtyMinutesFromDeparture() throws Exception {
        Trip cancelled = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T12:00:00Z", 20);
        cancelled.setStatus(tripStatuses.findByStatus(TripState.CANCELLED).orElseThrow());
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T09:29:59Z", 20);
        Trip atCutoff = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T09:30:00Z", 20);

        mvc.perform(asTourist(get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(atCutoff.getId().toString())));
    }

    @Test
    void listsAFullTripAsFull() throws Exception {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.TUKTUK, "2026-12-01T12:00:00Z", 4);
        booking(trip, 4);

        mvc.perform(asTourist(get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].seatsLeft").value(0))
            .andExpect(jsonPath("$[0].full").value(true));
    }

    // ----- AC4: invalid filters -----

    /** A malformed filter is refused with a message that names the filter and the value. */
    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
        "date, 2026-13-45",
        "date, tomorrow",
        "vehicleType, SPACESHIP",
        "companyId, not-an-id"
    })
    void refusesAMalformedFilterWithAClearMessage(String filter, String value) throws Exception {
        mvc.perform(asTourist(get(TRIPS).param(filter, value)))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", allOf(containsString(filter), containsString(value))));
    }

    /** A departure point is a hub name, at most 255 characters (the database column): a longer one is refused. */
    @Test
    void refusesADeparturePointLongerThanAHubName() throws Exception {
        mvc.perform(asTourist(get(TRIPS).param("departurePoint", "x".repeat(256))))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", allOf(containsString("departurePoint"), containsString("255"))));
    }

    @Test
    void acceptsADeparturePointAsLongAsAHubName() throws Exception {
        mvc.perform(asTourist(get(TRIPS).param("departurePoint", "x".repeat(255))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    // ----- One trip, for its booking page (SCRUM-59) -----

    @Test
    void showsOneTripWithWhatItsBookingPageNeeds() throws Exception {
        Trip trip = trip(companyA, "Hub Ria", VehicleCategory.TUKTUK, "2026-12-01T12:00:00Z", 4);
        trip.setTitle("Old town ride");
        booking(trip, 3);

        mvc.perform(asTourist(get(TRIPS + "/" + trip.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Old town ride"))
            .andExpect(jsonPath("$.companyName").value("Company A"))
            .andExpect(jsonPath("$.departurePoint").value("Hub Ria"))
            .andExpect(jsonPath("$.departureAddress").value("1 Test Street"))
            .andExpect(jsonPath("$.startTime").value("2026-12-01T12:00:00Z"))
            .andExpect(jsonPath("$.endTime").value("2026-12-01T13:00:00Z"))
            .andExpect(jsonPath("$.price").value(15.00))
            .andExpect(jsonPath("$.seatsLeft").value(1))
            .andExpect(jsonPath("$.maxSeatsPerPerson").value(4))
            .andExpect(jsonPath("$.bookable").value(true));
    }

    /** SCRUM-54 AC9: a trip without a vehicle or a driver is not listed, and its page is not found either. */
    @Test
    void aTripWithoutAVehicleOrADriverIsNotOfferedToTourists() throws Exception {
        Trip offered = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);
        Trip noDriver = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T12:00:00Z", 20);
        noDriver.setDriver(null);
        Trip noVehicle = trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T14:00:00Z", 20);
        noVehicle.setVehicle(null);

        mvc.perform(asTourist(get(TRIPS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(offered.getId().toString())));
        mvc.perform(asTourist(get(TRIPS + "/" + noDriver.getId()))).andExpect(status().isNotFound());
        mvc.perform(asTourist(get(TRIPS + "/" + noVehicle.getId()))).andExpect(status().isNotFound());
    }

    @Test
    void unknownTripIsNotFound() throws Exception {
        mvc.perform(asTourist(get(TRIPS + "/" + UUID.randomUUID())))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    // ----- Who can search -----

    @Test
    void requiresLoggingIn() throws Exception {
        mvc.perform(get(TRIPS)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ADMIN"})
    void isOnlyForTourists(String role) throws Exception {
        mvc.perform(as(role, get(TRIPS))).andExpect(status().isForbidden());
    }

    // ----- Filter options -----

    /** Every choice on the platform, with or without trips at the moment; not those of deactivated companies. */
    @Test
    void listsEveryDeparturePointCompanyAndVehicleType() throws Exception {
        trip(companyB, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);
        trip(companyA, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-02T10:00:00Z", 4);
        trip(companyB, "Hub Centro", VehicleCategory.TUKTUK, "2026-12-02T11:00:00Z", 4);
        hub(companyB, "Hub Estação"); // no trips
        Company deactivated = namedCompany("Company C");
        deactivated.setActive(false);
        hub(companies.save(deactivated), "Hub Closed");

        mvc.perform(asTourist(get(FILTER_OPTIONS)))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.departurePoints[*].name", contains("Hub Centro", "Hub Estação", "Hub Ria")))
            .andExpect(jsonPath("$.departurePoints[0].addresses", contains("1 Test Street")))
            .andExpect(jsonPath("$.companies[*].name", contains("Company A", "Company B")))
            .andExpect(jsonPath("$.companies[0].id").value(companyA.getId().toString()))
            .andExpect(jsonPath("$.vehicleTypes", contains("MOLICEIRO", "TUKTUK", "KART", "TOURIST_TRAIN")));
    }

    /** AC2: choosing a departure point that has no trips at the moment is an empty list, not an error. */
    @Test
    void aChoiceWithoutTripsFindsNoTrips() throws Exception {
        trip(companyA, "Hub Ria", VehicleCategory.MOLICEIRO, "2026-12-01T10:00:00Z", 20);
        hub(companyA, "Hub Estação");

        mvc.perform(asTourist(get(TRIPS).param("departurePoint", "Hub Estação")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void filterOptionsRequireLoggingIn() throws Exception {
        mvc.perform(get(FILTER_OPTIONS)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ADMIN"})
    void filterOptionsAreOnlyForTourists(String role) throws Exception {
        mvc.perform(as(role, get(FILTER_OPTIONS))).andExpect(status().isForbidden());
    }

    // ----- Helpers -----

    private MockHttpServletRequestBuilder asTourist(MockHttpServletRequestBuilder request) {
        return as("TOURIST", request);
    }

    /** The request carries a Keycloak-shaped access token of a user with this realm role. */
    private MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        String sub = UUID.randomUUID().toString();
        when(jwtDecoder.decode(anyString())).thenReturn(
                KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE, role));
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer token-" + sub);
    }

    /** A scheduled trip of one hour, at 15.00 per seat; the hub is created once per company and name. */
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

    /** A hub without trips. */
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
