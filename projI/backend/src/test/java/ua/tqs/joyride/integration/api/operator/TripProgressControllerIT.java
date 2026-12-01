package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.MutableClock;

/**
 * REST API of starting, ending and correcting actual trip times (SCRUM-57):
 * {@code PUT /api/v1/company/trips/{id}/state} and {@code PUT /api/v1/company/trips/{id}/actual-times}.
 * Time and transition rules are unit-tested in {@code TripProgressServiceTest}, {@code TripTimesServiceTest} and
 * {@code TripTimeRulesTest}; concurrent start locks live in {@link OperatorConcurrencyIT}.
 */
@ApiIntegrationTest
@Transactional
class TripProgressControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant NOW = Instant.parse("2026-12-02T16:30:00Z");
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final Instant STARTED = Instant.parse("2026-12-02T16:05:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private MutableClock clock;

    @Autowired
    private EntityManager em;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private UserRepository users;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private NotificationRepository notifications;

    private Company companyA;
    private Hub hubA;
    private Trip trip;
    private Vehicle vehicle;
    private Driver driver;
    private Jwt operatorA;
    private Jwt operatorB;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        companyA = companies.save(TestData.company());
        Company companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        vehicle = vehicle("BUS-01", VehicleState.RESERVED);
        driver = driver("Ana", "Sample", "AV-000001");
        trip = trip("Ria at sunset", START, END, TripState.SCHEDULED, vehicle, driver);
        operatorA = fixtures.operatorOf(companyA);
        operatorB = fixtures.operatorOf(companyB);
    }

    @Test
    void startsTripPutsVehicleInUseAndExpiresOnlyUnpaidBookings() throws Exception {
        Tourist tourist = tourist();
        Booking unpaid = booking(trip, tourist, BookingState.PENDING_PAYMENT);
        Booking paid = booking(trip, tourist, BookingState.CONFIRMED);

        changeState(operatorA, trip.getId(), "IN_PROGRESS", STARTED.toString())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.actualStart").value(STARTED.toString()))
            .andExpect(jsonPath("$.actualEnd").value(nullValue()));

        em.flush();
        em.clear();
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.IN_USE);
        assertThat(stateOf(unpaid)).isEqualTo(BookingState.EXPIRED);
        assertThat(stateOf(paid)).isEqualTo(BookingState.CONFIRMED);
    }

    @Test
    void endsTripFreesVehicleAndCompletesPaidBookings() throws Exception {
        startedAt(trip, STARTED);
        Booking paid = booking(trip, tourist(), BookingState.CONFIRMED);

        changeState(operatorA, trip.getId(), "COMPLETED", "2026-12-02T16:25:00Z")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("COMPLETED"))
            .andExpect(jsonPath("$.actualEnd").value("2026-12-02T16:25:00Z"));

        em.flush();
        em.clear();
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
        assertThat(stateOf(paid)).isEqualTo(BookingState.COMPLETED);
    }

    @Test
    void endingKeepsVehicleReservedWhenAnotherScheduledTripUsesIt() throws Exception {
        startedAt(trip, STARTED);
        trip("Evening canal", Instant.parse("2026-12-02T19:00:00Z"), Instant.parse("2026-12-02T20:00:00Z"),
            TripState.SCHEDULED, vehicle, driver("Rui", "Sample", "AV-000002"));

        changeState(operatorA, trip.getId(), "COMPLETED", NOW.toString()).andExpect(status().isOk());
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void correctsTimesOfInProgressAndCompletedTripsAndNotifiesTourists() throws Exception {
        startedAt(trip, STARTED);
        correct(operatorA, trip.getId(), "2026-12-02T16:02:00Z", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.actualStart").value("2026-12-02T16:02:00Z"));

        Trip morning = completed("Morning canal", "2026-12-02T10:05:00Z", "2026-12-02T11:35:00Z");
        Tourist tourist = tourist();
        booking(morning, tourist, BookingState.COMPLETED);

        correct(operatorA, morning.getId(), "2026-12-02T10:10:00Z", "2026-12-02T11:40:00Z")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("COMPLETED"));

        List<Notification> received = notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId());
        assertThat(received).singleElement().satisfies(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.TRIP_TIMES_CORRECTED);
            assertThat(n.getMessage()).contains("Morning canal", "corrected");
        });
    }

    @Test
    void mapsRepresentativeBusinessRuleRefusals() throws Exception {
        // Start in future -> 422
        changeState(operatorA, trip.getId(), "IN_PROGRESS", "2026-12-02T16:31:00Z")
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("cannot be in the future")));

        // Start without time -> 422
        mvc.perform(fixtures.as(operatorA, put(TRIPS + "/" + trip.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"IN_PROGRESS\"}")))
            .andExpect(status().isUnprocessableContent());

        // Correct scheduled trip or expired correction window -> 422
        correct(operatorA, trip.getId(), "2026-12-02T16:05:00Z", null).andExpect(status().isUnprocessableContent());
        Trip yesterday = completed("Yesterday", "2026-12-01T10:05:00Z", "2026-12-01T11:35:00Z");
        correct(operatorA, yesterday.getId(), "2026-12-01T10:10:00Z", null)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("correction period has ended")));
    }

    @Test
    void enforcesOwnershipNotFoundAndOperatorRole() throws Exception {
        changeState(operatorB, trip.getId(), "IN_PROGRESS", STARTED.toString()).andExpect(status().isForbidden());
        correct(operatorB, trip.getId(), STARTED.toString(), null).andExpect(status().isForbidden());

        changeState(operatorA, UUID.randomUUID(), "IN_PROGRESS", NOW.toString()).andExpect(status().isNotFound());
        correct(operatorA, UUID.randomUUID(), STARTED.toString(), null).andExpect(status().isNotFound());

        mvc.perform(put(TRIPS + "/" + trip.getId() + "/actual-times")
                .contentType(MediaType.APPLICATION_JSON).content("{\"actualStart\": \"2026-12-02T16:02:00Z\"}"))
            .andExpect(status().isUnauthorized());
    }

    private ResultActions changeState(Jwt operator, UUID tripId, String state, String at) throws Exception {
        return mvc.perform(fixtures.as(operator, put(TRIPS + "/" + tripId + "/state")
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(Map.of("state", state, "at", at)))));
    }

    private ResultActions correct(Jwt operator, UUID tripId, String actualStart, String actualEnd) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("actualStart", actualStart);
        body.put("actualEnd", actualEnd);
        return mvc.perform(fixtures.as(operator, put(TRIPS + "/" + tripId + "/actual-times")
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private Trip trip(String title, Instant start, Instant end, TripState state, Vehicle assignedVehicle,
            Driver assignedDriver) {
        Trip created = TestData.trip(companyA, hubA, assignedVehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setDriver(assignedDriver);
        created.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trips.save(created);
    }

    private void startedAt(Trip target, Instant startedAt) {
        target.setStatus(tripStatuses.findByStatus(TripState.IN_PROGRESS).orElseThrow());
        target.setActualStart(startedAt);
        trips.save(target);
        if (target.getVehicle() != null) {
            target.getVehicle().setStatus(vehicleStatuses.findByStatus(VehicleState.IN_USE).orElseThrow());
            vehicles.save(target.getVehicle());
        }
    }

    private Trip completed(String title, String startedAt, String endedAt) {
        Instant started = Instant.parse(startedAt);
        Instant ended = Instant.parse(endedAt);
        Trip created = trip(title, started.minusSeconds(300), ended.minusSeconds(300), TripState.COMPLETED, null, null);
        created.setActualStart(started);
        created.setActualEnd(ended);
        return trips.save(created);
    }

    private Vehicle vehicle(String code, VehicleState state) {
        Vehicle created = TestData.vehicle(companyA, hubA);
        created.setCode(code);
        created.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        created.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(created);
    }

    private Driver driver(String firstName, String lastName, String licenceNumber) {
        Driver created = TestData.driver(companyA);
        created.setFname(firstName);
        created.setLname(lastName);
        created.setLicenceNumber(licenceNumber);
        return drivers.save(created);
    }

    private Tourist tourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        return tourists.save(tourist);
    }

    private Booking booking(Trip target, Tourist tourist, BookingState state) {
        Booking booking = new Booking();
        booking.setTrip(target);
        booking.setTourist(tourist);
        booking.setSeats(2);
        booking.setPrice(new BigDecimal("30.00"));
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(NOW.minusSeconds(600));
        return bookings.save(booking);
    }

    private VehicleState stateOf(Vehicle target) {
        return vehicleStatuses.findById(vehicles.findById(target.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }

    private BookingState stateOf(Booking target) {
        return bookingStatuses.findById(bookings.findById(target.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }
}
