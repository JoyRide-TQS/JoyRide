package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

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
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Itinerary;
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
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.RecordingPaymentGateway;

/**
 * REST API of changing and cancelling trips (SCRUM-55): {@code PUT /api/v1/company/trips/{id}} and
 * {@code PUT /api/v1/company/trips/{id}/state}. Runs without outer test rollback so {@code RefundSender}'s
 * {@code afterCommit} hook really fires and is verified through {@link RecordingPaymentGateway}. Rules are unit-tested
 * in {@code TripChangeServiceTest} and {@code TripCancellationServiceTest}.
 */
@ApiIntegrationTest
class TripChangeControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private RecordingPaymentGateway gateway;

    @Autowired
    private JdbcTemplate jdbc;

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
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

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
    private PaymentRepository payments;

    @Autowired
    private PaymentAllocRepository paymentAllocs;

    @Autowired
    private PaymentMethodRepository paymentMethods;

    @Autowired
    private ItineraryRepository itineraries;

    @Autowired
    private NotificationRepository notifications;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Trip trip;
    private Jwt operatorA;
    private Jwt operatorB;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        hubA.setOpeningHours(LocalTime.of(8, 0));
        hubA.setClosingHours(LocalTime.of(2, 0));
        hubA = hubs.save(hubA);
        trip = trip(companyA, hubA, "Ria at sunset", START, END);
        operatorA = fixtures.operatorOf(companyA);
        operatorB = fixtures.operatorOf(companyB);
    }

    @AfterEach
    void tearDown() {
        for (String table : List.of("notification", "refund", "payment_alloc", "payment_booking", "payment",
                "booking", "itinerary_trip", "itinerary", "trip", "maintenance_ticket", "vehicle", "driver", "hub",
                "tourist", "operator", "users", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    @Test
    void reschedulesTripKeepsBookingPricesSetsRescheduledAtAndNotifiesTourist() throws Exception {
        Tourist tourist = tourist();
        Booking booked = booking(trip, tourist, 2, BookingState.CONFIRMED);
        Map<String, Object> body = changes("2026-12-02T18:00:00Z", "2026-12-02T20:00:00Z", 25, "25.00");
        body.put("title", "Ria at night");

        change(operatorA, body)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Ria at night"))
            .andExpect(jsonPath("$.capacity").value(25))
            .andExpect(jsonPath("$.pricePerSeat").value(25.0));

        Booking after = bookings.findById(booked.getId()).orElseThrow();
        assertThat(stateOf(after)).isEqualTo(BookingState.CONFIRMED);
        assertThat(after.getPrice()).isEqualByComparingTo("30.00");
        assertThat(after.getRescheduledAt()).isEqualTo(ApiTestConfiguration.NOW);
        List<Notification> received = notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId());
        assertThat(received).singleElement().satisfies(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.TRIP_RESCHEDULED);
            assertThat(n.getMessage()).contains("rescheduled", "full refund");
        });
    }

    @Test
    void vehicleSentToMaintenanceWithdrawsFromTripAndNotifiesBookedTourists() throws Exception {
        Vehicle vehicle = vehicle(companyA, "BUS-01");
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.RESERVED).orElseThrow());
        vehicles.save(vehicle);
        assign(trip, vehicle, driver(companyA, "Ana", "Sample", "AV-000001"));
        Tourist tourist = tourist();
        Booking booked = booking(trip, tourist, 2, BookingState.CONFIRMED);

        mvc.perform(fixtures.as(operatorA, post("/api/v1/maintenance-tickets")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("vehicleId", vehicle.getId().toString(),
                    "title", "Broken engine", "priority", "HIGH")))))
            .andExpect(status().isCreated());

        assertThat(trips.findById(trip.getId()).orElseThrow().getVehicle()).isNull();
        assertThat(stateOf(bookings.findById(booked.getId()).orElseThrow())).isEqualTo(BookingState.CONFIRMED);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId())).singleElement()
            .satisfies(n -> assertThat(n.getType()).isEqualTo(NotificationType.TRIP_VEHICLE_WITHDRAWN));
    }

    @Test
    void cancelsTripFreesResourcesRefundsOnlineBookingsAndLeavesOtherItineraryTripsConfirmed() throws Exception {
        Vehicle vehicle = vehicle(companyA, "BUS-01");
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.RESERVED).orElseThrow());
        vehicles.save(vehicle);
        assign(trip, vehicle, driver(companyA, "Ana", "Sample", "AV-000001"));
        Tourist onlineTourist = tourist();
        Booking paidOnline = booking(trip, onlineTourist, 3, BookingState.CONFIRMED);
        payment(paidOnline, PaymentMethodType.CARD);

        Tourist cashTourist = tourist();
        Booking cash = booking(trip, cashTourist, 1, BookingState.CONFIRMED);
        payment(cash, PaymentMethodType.CASH);

        Tourist expiredTourist = tourist();
        Booking expired = booking(trip, expiredTourist, 1, BookingState.EXPIRED);

        // Itinerary booking: only this trip's booking is cancelled
        Trip otherTrip = trip(companyB, hubs.save(TestData.hub(companyB, null)), "Costa Nova",
            Instant.parse("2026-12-02T19:00:00Z"), Instant.parse("2026-12-02T20:00:00Z"));
        Itinerary itinerary = itineraries.save(TestData.itinerary(
            users.findById(onlineTourist.getUserId()).orElseThrow(), companyA));
        Booking otherItineraryBooking = booking(otherTrip, onlineTourist, 2, BookingState.CONFIRMED);
        paidOnline.setItinerary(itinerary);
        otherItineraryBooking.setItinerary(itinerary);
        bookings.saveAll(List.of(paidOnline, otherItineraryBooking));
        payment(otherItineraryBooking, PaymentMethodType.MB_WAY);

        cancel(operatorA, trip)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CANCELLED"))
            .andExpect(jsonPath("$.vehicleId").value(nullValue()))
            .andExpect(jsonPath("$.driverId").value(nullValue()))
            .andExpect(jsonPath("$.visibleToTourists").value(false));

        Trip savedTrip = trips.findById(trip.getId()).orElseThrow();
        assertThat(tripStatuses.findById(savedTrip.getStatus().getId()).orElseThrow().getStatus())
            .isEqualTo(TripState.CANCELLED);
        assertThat(savedTrip.getVehicle()).isNull();
        assertThat(savedTrip.getDriver()).isNull();
        assertThat(vehicleStatuses.findById(vehicles.findById(vehicle.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(stateOf(bookings.findById(paidOnline.getId()).orElseThrow())).isEqualTo(BookingState.CANCELLED);
        assertThat(stateOf(bookings.findById(cash.getId()).orElseThrow())).isEqualTo(BookingState.CANCELLED);
        assertThat(stateOf(bookings.findById(expired.getId()).orElseThrow())).isEqualTo(BookingState.EXPIRED);
        assertThat(stateOf(bookings.findById(otherItineraryBooking.getId()).orElseThrow()))
            .isEqualTo(BookingState.CONFIRMED);
        assertThat(gateway.refunds()).containsExactly(
            new RecordingPaymentGateway.Refund(paidOnline.getId(), new BigDecimal("45.00")));
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(onlineTourist.getUserId())).singleElement()
            .satisfies(n -> assertThat(n.getType()).isEqualTo(NotificationType.TRIP_CANCELLED));
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(expiredTourist.getUserId())).isEmpty();
    }

    @Test
    void mapsValidationAndRepresentativeRuleRefusalsOnChangeAndCancel() throws Exception {
        // 400: invalid capacity & missing state
        change(operatorA, changes(START.toString(), END.toString(), 0, "15.00"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("capacity")));
        mvc.perform(fixtures.as(operatorA, put(TRIPS + "/" + trip.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{}")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("state")));

        // 422: capacity below booked seats
        booking(trip, tourist(), 6, BookingState.CONFIRMED);
        change(operatorA, changes(START.toString(), END.toString(), 4, "15.00"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("6 seats")));

        // 422: reschedule clashing with another trip of the assigned vehicle
        Vehicle bus = vehicle(companyA, "BUS-01");
        assign(trip, bus, driver(companyA, "Ana", "Sample", "AV-000001"));
        Trip other = trip(companyA, hubA, "Evening", Instant.parse("2026-12-02T18:00:00Z"),
            Instant.parse("2026-12-02T19:00:00Z"));
        assign(other, bus, driver(companyA, "Rui", "Sample", "AV-000002"));
        change(operatorA, changes("2026-12-02T17:30:00Z", "2026-12-02T18:30:00Z", 20, "15.00"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("BUS-01")));

        // 422: non-scheduled trip cannot be changed or cancelled
        trip.setStatus(tripStatuses.findByStatus(TripState.COMPLETED).orElseThrow());
        trips.save(trip);
        cancel(operatorA, trip).andExpect(status().isUnprocessableContent());
    }

    @Test
    void enforcesOwnershipNotFoundAndOperatorRole() throws Exception {
        change(operatorB, changes("2026-12-02T18:00:00Z", "2026-12-02T19:30:00Z", 20, "15.00"))
            .andExpect(status().isForbidden());
        cancel(operatorB, trip).andExpect(status().isForbidden());

        mvc.perform(fixtures.as(operatorA, put(TRIPS + "/" + UUID.randomUUID() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"CANCELLED\"}")))
            .andExpect(status().isNotFound());
        mvc.perform(put(TRIPS + "/" + trip.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"CANCELLED\"}"))
            .andExpect(status().isUnauthorized());
    }

    private ResultActions change(Jwt operator, Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operator, put(TRIPS + "/" + trip.getId())
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private ResultActions cancel(Jwt operator, Trip target) throws Exception {
        return mvc.perform(fixtures.as(operator, put(TRIPS + "/" + target.getId() + "/state")
            .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"CANCELLED\"}")));
    }

    private Map<String, Object> changes(String start, String end, int capacity, String price) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Ria at sunset");
        body.put("hubId", hubA.getId().toString());
        body.put("route", List.of(
            Map.of("name", "Canal Central", "latitude", 40.6411, "longitude", -8.6536),
            Map.of("name", "Costa Nova", "latitude", 40.6119, "longitude", -8.7517)));
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        body.put("capacity", capacity);
        body.put("pricePerSeat", new BigDecimal(price));
        return body;
    }

    private Trip trip(Company company, Hub hub, String title, Instant start, Instant end) {
        Trip created = TestData.trip(company, hub, null);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(created);
    }

    private Vehicle vehicle(Company company, String code) {
        Vehicle vehicle = TestData.vehicle(company, hubA);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        return vehicles.save(vehicle);
    }

    private Driver driver(Company company, String firstName, String lastName, String licenceNumber) {
        Driver driver = TestData.driver(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceNumber(licenceNumber);
        return drivers.save(driver);
    }

    private void assign(Trip target, Vehicle vehicle, Driver driver) {
        target.setVehicle(vehicle);
        target.setDriver(driver);
        trips.save(target);
    }

    private Tourist tourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        return tourists.save(tourist);
    }

    private Booking booking(Trip target, Tourist tourist, int seats, BookingState state) {
        Booking booking = new Booking();
        booking.setTrip(target);
        booking.setTourist(tourist);
        booking.setSeats(seats);
        booking.setPrice(target.getPrice().multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(Instant.parse("2026-12-01T08:55:00Z"));
        return bookings.save(booking);
    }

    private void payment(Booking booking, PaymentMethodType method) {
        Payment payment = new Payment();
        payment.setMethod(paymentMethods.findByMethod(method).orElseThrow());
        payment.setAmount(booking.getPrice());
        payment.setTourist(booking.getTourist());
        payments.save(payment);
        PaymentAlloc allocation = new PaymentAlloc();
        allocation.setPayment(payment);
        allocation.setBooking(booking);
        allocation.setAmount(booking.getPrice());
        allocation.setCompany(booking.getTrip().getCompany());
        paymentAllocs.save(allocation);
    }

    private BookingState stateOf(Booking booking) {
        return bookingStatuses.findById(booking.getStatus().getId()).orElseThrow().getStatus();
    }
}
