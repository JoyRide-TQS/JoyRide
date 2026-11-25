package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.service.payment.PaymentSplit;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of the revenue dashboard (SCRUM-72): {@code GET /api/v1/companies/{companyId}/revenue}, with the optional
 * {@code from} and {@code to} dates (AC4; both days included, the last 30 days by default). Real trips, bookings,
 * payments, their company parts ({@code payment_alloc}) and refunds in PostgreSQL. "Now" is 2026-12-01 10:00 UTC
 * (10:00 in Lisbon, GMT in winter), so the default period is 2026-11-02 to 2026-12-01.
 * <p>
 * The answer: {@code from}, {@code to}, {@code total}; {@code days} (only days with money, oldest first:
 * {@code received}, {@code refunded}, {@code revenue}); {@code trips} ({@code title}, {@code departure} and
 * {@code arrival} of its route, {@code scheduledStart}, {@code revenue}) and {@code vehicles} ({@code code},
 * {@code type}, {@code revenue}), both from the highest revenue to the lowest. Revenue is a company's part of the
 * payments confirmed in the period minus the refunds made in it, each on its own day in Lisbon time.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class, RevenueControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same codes and titles in several tests read better inline
class RevenueControllerIT {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestCurrentUserProvider currentUser;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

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

    @Autowired
    private PaymentRepository payments;

    @Autowired
    private PaymentAllocRepository allocations;

    @Autowired
    private RefundRepository refunds;

    private Company companyA;
    private Company companyB;
    private Hub harbour;
    private Hub hubOfB;
    private Vehicle boat;
    private Vehicle tuktuk;
    private Vehicle vehicleOfB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        harbour = hubs.save(TestData.hub(companyA, null));
        hubOfB = hubs.save(TestData.hub(companyB, null));
        boat = vehicle(companyA, harbour, "BOAT-01", VehicleCategory.MOLICEIRO);
        tuktuk = vehicle(companyA, harbour, "TUK-01", VehicleCategory.TUKTUK);
        vehicleOfB = vehicle(companyB, hubOfB, "THEIRS-01", VehicleCategory.MOLICEIRO);
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        // Children before parents, for the foreign keys
        for (String table : List.of("refund", "payment_alloc", "payment_booking", "payment", "booking", "trip",
                "vehicle", "hub", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC10: only my company -----

    @Nested
    class Access {

        @Test
        void refusesAnotherCompanysRevenue() { // AC10, BR3
            Trip theirs = trip(companyB, hubOfB, vehicleOfB, "Their trip", at("2026-11-20T15:00:00Z"));
            pay(at("2026-11-20T09:00:00Z"), theirs, "40.00");

            revenueOf(companyB.getId()).then().statusCode(403)
                .body("total", nullValue());
        }

        @Test
        void refusesACompanyThatDoesNotExistAsAnotherCompany() { // AC10: nothing tells whether it exists
            revenueOf(UUID.randomUUID()).then().statusCode(403);
        }

        @Test
        void countsOnlyMyCompanysPayments() { // AC10
            Trip mine = trip(companyA, harbour, boat, "My trip", at("2026-11-20T15:00:00Z"));
            Trip theirs = trip(companyB, hubOfB, vehicleOfB, "Their trip", at("2026-11-20T15:00:00Z"));
            pay(at("2026-11-20T09:00:00Z"), mine, "25.00");
            pay(at("2026-11-20T09:30:00Z"), theirs, "40.00");

            myRevenue().then().statusCode(200)
                .body("trips.title", contains("My trip"))
                .body("vehicles.code", contains("BOAT-01"));
            assertThat(money(myRevenue(), "total")).isEqualByComparingTo("25.00");
        }

        @Test
        void refusesATourist() { // AC10: only operators
            currentUser.logInAsTourist(UUID.randomUUID());

            myRevenue().then().statusCode(403);
        }

        @Test
        void refusesARequestWithoutAToken() {
            RestAssured.requestSpecification = null;

            myRevenue().then().statusCode(401);
        }
    }

    // ----- AC4, AC11: the period -----

    @Nested
    class Period {

        @Test
        void isTheLast30DaysWhenNoneIsChosen() { // AC4
            Trip trip = trip(companyA, harbour, boat, "Canal tour", at("2026-12-05T15:00:00Z"));
            pay(at("2026-11-01T23:59:00Z"), trip, "11.00"); // 31 days ago: left out
            pay(at("2026-11-02T00:00:00Z"), trip, "13.00"); // the first day of the 30
            pay(at("2026-12-01T09:00:00Z"), trip, "17.00"); // today

            Response revenue = myRevenue();

            revenue.then().statusCode(200)
                .body("from", equalTo("2026-11-02"))
                .body("to", equalTo("2026-12-01"))
                .body("days.day", contains("2026-11-02", "2026-12-01"));
            assertThat(money(revenue, "total")).isEqualByComparingTo("30.00");
        }

        @Test
        void includesBothChosenDays() { // AC4
            Trip trip = trip(companyA, harbour, boat, "Canal tour", at("2026-12-05T15:00:00Z"));
            pay(at("2026-11-09T23:59:00Z"), trip, "1.00");
            pay(at("2026-11-10T00:00:00Z"), trip, "2.00");
            pay(at("2026-11-12T23:59:00Z"), trip, "4.00");
            pay(at("2026-11-13T00:00:00Z"), trip, "8.00");

            Response revenue = revenueBetween("2026-11-10", "2026-11-12");

            revenue.then().statusCode(200)
                .body("from", equalTo("2026-11-10"))
                .body("to", equalTo("2026-11-12"))
                .body("days.day", contains("2026-11-10", "2026-11-12"));
            assertThat(money(revenue, "total")).isEqualByComparingTo("6.00");
        }

        @Test
        void refusesAStartAfterTheEnd() { // AC4
            revenueBetween("2026-11-13", "2026-11-12").then().statusCode(422)
                .body("detail", containsString("start date"));
        }

        @Test
        void refusesADateThatIsNotADate() {
            given().queryParam("from", "10/11/2026").when().get(path(companyA.getId())).then().statusCode(400);
        }

        @Test
        void showsZeroAndNoDaysWhenThereIsNoRevenue() { // AC11
            Response revenue = myRevenue();

            revenue.then().statusCode(200)
                .body("days", empty())
                .body("trips", empty())
                .body("vehicles", empty());
            assertThat(money(revenue, "total")).isEqualByComparingTo("0.00");
        }
    }

    // ----- AC1, AC5 to AC7, AC9: what counts and when -----

    @Nested
    class Money {

        @Test
        void addsUpEachDaysPaymentsMinusItsRefunds() { // AC1
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T15:00:00Z"));
            Booking first = pay(at("2026-11-20T09:00:00Z"), canal, "20.00");
            pay(at("2026-11-20T17:00:00Z"), canal, "15.00");
            pay(at("2026-11-21T09:00:00Z"), canal, "30.00");
            refund(first, at("2026-11-21T10:00:00Z"), "20.00", RefundStatus.SUCCEEDED);

            Response revenue = myRevenue();

            revenue.then().statusCode(200).body("days.day", contains("2026-11-20", "2026-11-21"));
            assertThat(money(revenue, "days[0].received")).isEqualByComparingTo("35.00");
            assertThat(money(revenue, "days[0].refunded")).isEqualByComparingTo("0.00");
            assertThat(money(revenue, "days[0].revenue")).isEqualByComparingTo("35.00");
            assertThat(money(revenue, "days[1].received")).isEqualByComparingTo("30.00");
            assertThat(money(revenue, "days[1].refunded")).isEqualByComparingTo("20.00");
            assertThat(money(revenue, "days[1].revenue")).isEqualByComparingTo("10.00");
            assertThat(money(revenue, "total")).isEqualByComparingTo("45.00");
        }

        @Test
        void subtractsARefundOnTheDayItWasMade() { // AC6
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-13T15:00:00Z"));
            Booking booking = pay(at("2026-11-10T10:00:00Z"), canal, "20.00");
            refund(booking, at("2026-11-12T10:00:00Z"), "10.00", RefundStatus.SUCCEEDED);

            Response revenue = revenueBetween("2026-11-01", "2026-11-30");

            revenue.then().statusCode(200).body("days.day", contains("2026-11-10", "2026-11-12"));
            assertThat(money(revenue, "days[0].revenue")).isEqualByComparingTo("20.00");
            assertThat(money(revenue, "days[1].revenue")).isEqualByComparingTo("-10.00");
            assertThat(money(revenue, "trips[0].revenue")).isEqualByComparingTo("10.00");
        }

        @Test
        void aRefundStillBeingSentIsSubtractedWhenItWasRecorded() { // the refund is owed from then (RefundRetryJob)
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T15:00:00Z"));
            Booking booking = pay(at("2026-11-20T10:00:00Z"), canal, "20.00");
            refund(booking, at("2026-11-21T10:00:00Z"), "20.00", RefundStatus.PENDING);

            Response revenue = myRevenue();

            assertThat(money(revenue, "days[1].refunded")).isEqualByComparingTo("20.00");
            assertThat(money(revenue, "total")).isEqualByComparingTo("0.00");
        }

        @Test
        void countsEachPaymentOnItsDayInLisbon() { // AC5, BR32: summer time, Lisbon is UTC+1
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-07-20T15:00:00Z"));
            pay(at("2026-07-14T22:59:00Z"), canal, "10.00"); // 23:59 in Lisbon
            pay(at("2026-07-14T23:01:00Z"), canal, "12.00"); // 00:01 the next day in Lisbon

            Response revenue = revenueBetween("2026-07-01", "2026-07-31");

            revenue.then().statusCode(200).body("days.day", contains("2026-07-14", "2026-07-15"));
            assertThat(money(revenue, "days[0].revenue")).isEqualByComparingTo("10.00");
            assertThat(money(revenue, "days[1].revenue")).isEqualByComparingTo("12.00");
        }

        @Test
        void aPeriodInSummerStartsAtMidnightInLisbon() { // AC4, BR32
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-07-20T15:00:00Z"));
            pay(at("2026-07-09T22:59:00Z"), canal, "1.00"); // 9 July, 23:59 in Lisbon
            pay(at("2026-07-09T23:00:00Z"), canal, "2.00"); // 10 July, 00:00 in Lisbon

            assertThat(money(revenueBetween("2026-07-10", "2026-07-10"), "total")).isEqualByComparingTo("2.00");
        }

        @Test
        void onlyConfirmedMoneyCounts() { // AC7
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T15:00:00Z"));
            pay(at("2026-11-20T10:00:00Z"), canal, "20.00");
            // Waiting for Stripe, and paid too late (given back whole): no company part was ever recorded
            unconfirmedPayment(canal, BookingState.PENDING_PAYMENT, PaymentStatus.PENDING, "30.00");
            unconfirmedPayment(canal, BookingState.EXPIRED, PaymentStatus.REFUNDED, "40.00");

            assertThat(money(myRevenue(), "total")).isEqualByComparingTo("20.00");
        }

        @Test
        void countsOnlyMyShareOfAnItineraryPaymentUnderItsOwnTripAndVehicle() { // AC9, BR25
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T10:00:00Z"));
            Trip tuk = trip(companyA, harbour, tuktuk, "Old town by tuk-tuk", at("2026-11-25T14:00:00Z"));
            Trip theirs = trip(companyB, hubOfB, vehicleOfB, "Their lagoon tour", at("2026-11-25T17:00:00Z"));
            payTogether(at("2026-11-20T10:00:00Z"), List.of(canal, tuk, theirs), List.of("12.00", "8.00", "30.00"));

            Response revenue = myRevenue();

            revenue.then().statusCode(200)
                .body("trips.title", contains("Canal tour", "Old town by tuk-tuk"))
                .body("vehicles.code", contains("BOAT-01", "TUK-01"));
            assertThat(money(revenue, "trips[0].revenue")).isEqualByComparingTo("12.00");
            assertThat(money(revenue, "trips[1].revenue")).isEqualByComparingTo("8.00");
            assertThat(money(revenue, "total")).isEqualByComparingTo("20.00");
        }
    }

    // ----- AC2, AC3: by trip and by vehicle -----

    @Nested
    class Breakdown {

        @Test
        void showsEachTripsRouteDateAndRevenueFromTheHighestToTheLowest() { // AC2
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T10:00:00Z"));
            Trip lagoon = trip(companyA, harbour, boat, "Lagoon at sunset", at("2026-11-26T17:30:00Z"));
            pay(at("2026-11-20T10:00:00Z"), canal, "15.00");
            pay(at("2026-11-20T11:00:00Z"), lagoon, "45.00");
            pay(at("2026-11-21T10:00:00Z"), canal, "15.00");

            Response revenue = myRevenue();

            revenue.then().statusCode(200)
                .body("trips.title", contains("Lagoon at sunset", "Canal tour"))
                .body("trips[0].tripId", equalTo(lagoon.getId().toString()))
                .body("trips[0].departure", equalTo("Canal Central"))
                .body("trips[0].arrival", equalTo("Costa Nova"))
                .body("trips[0].scheduledStart", equalTo("2026-11-26T17:30:00Z"))
                .body("trips[0].vehicleCode", equalTo("BOAT-01"));
            assertThat(money(revenue, "trips[0].revenue")).isEqualByComparingTo("45.00");
            assertThat(money(revenue, "trips[1].revenue")).isEqualByComparingTo("30.00");
        }

        @Test
        void showsEachVehiclesCodeTypeAndRevenueFromTheHighestToTheLowest() { // AC3
            Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T10:00:00Z"));
            Trip tuk = trip(companyA, harbour, tuktuk, "Old town by tuk-tuk", at("2026-11-25T14:00:00Z"));
            pay(at("2026-11-20T10:00:00Z"), canal, "15.00");
            pay(at("2026-11-20T11:00:00Z"), tuk, "22.00");
            pay(at("2026-11-21T10:00:00Z"), canal, "5.00");

            Response revenue = myRevenue();

            revenue.then().statusCode(200)
                .body("vehicles.code", contains("TUK-01", "BOAT-01"))
                .body("vehicles.type", contains("TUKTUK", "MOLICEIRO"))
                .body("vehicles[0].vehicleId", equalTo(tuktuk.getId().toString()));
            assertThat(money(revenue, "vehicles[0].revenue")).isEqualByComparingTo("22.00");
            assertThat(money(revenue, "vehicles[1].revenue")).isEqualByComparingTo("20.00");
        }

        @Test
        void aTripWithoutAVehicleIsCountedWithoutOne() { // its vehicle was taken out of service (SCRUM-56)
            Trip withdrawn = trip(companyA, harbour, null, "Canal tour", at("2026-11-25T10:00:00Z"));
            pay(at("2026-11-20T10:00:00Z"), withdrawn, "15.00");

            Response revenue = myRevenue();

            revenue.then().statusCode(200)
                .body("trips[0].vehicleCode", nullValue())
                .body("vehicles[0].vehicleId", nullValue())
                .body("vehicles[0].code", nullValue());
            assertThat(money(revenue, "vehicles[0].revenue")).isEqualByComparingTo("15.00");
        }
    }

    // ----- helpers -----

    private Response myRevenue() {
        return revenueOf(companyA.getId());
    }

    private static Response revenueOf(UUID companyId) {
        return given().when().get(path(companyId));
    }

    private Response revenueBetween(String from, String to) {
        return given().queryParam("from", from).queryParam("to", to).when().get(path(companyA.getId()));
    }

    private static String path(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/revenue";
    }

    private static BigDecimal money(Response response, String path) {
        return new BigDecimal(response.path(path).toString());
    }

    private static Instant at(String instant) {
        return Instant.parse(instant);
    }

    private Vehicle vehicle(Company company, Hub hub, String code, VehicleCategory type) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(type).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicles.save(vehicle);
    }

    /** A one-hour trip from Canal Central to Costa Nova; a null vehicle is none. */
    private Trip trip(Company company, Hub hub, Vehicle vehicle, String title, Instant start) {
        Trip created = TestData.trip(company, hub, vehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(start.plus(1, ChronoUnit.HOURS));
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(created);
    }

    private Booking booking(Trip trip, BookingState state, String price, Instant createdAt) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(new BigDecimal(price));
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(createdAt);
        return bookings.save(booking);
    }

    /** A booking of the trip paid online and confirmed by Stripe at this instant. */
    private Booking pay(Instant confirmedAt, Trip trip, String price) {
        return payTogether(confirmedAt, List.of(trip), List.of(price)).get(0);
    }

    /** One payment, confirmed at this instant, of a booking of each trip (an itinerary, BR25). */
    private List<Booking> payTogether(Instant confirmedAt, List<Trip> paidTrips, List<String> prices) {
        Instant createdAt = confirmedAt.minus(2, ChronoUnit.MINUTES);
        List<Booking> paid = new ArrayList<>();
        for (int i = 0; i < paidTrips.size(); i++) {
            paid.add(booking(paidTrips.get(i), BookingState.CONFIRMED, prices.get(i), createdAt));
        }
        Payment payment = new Payment();
        payment.setAmount(paid.stream().map(Booking::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add));
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setCreatedAt(createdAt);
        payment.setConfirmedAt(confirmedAt);
        payment.getBookings().addAll(paid);
        Payment saved = payments.save(payment);
        allocations.saveAll(PaymentSplit.allocate(saved, paid));
        return paid;
    }

    /** A payment that was never confirmed, so no company part was recorded. */
    private void unconfirmedPayment(Trip trip, BookingState bookingState, PaymentStatus status, String price) {
        Booking booking = booking(trip, bookingState, price, at("2026-11-20T09:00:00Z"));
        Payment payment = new Payment();
        payment.setAmount(booking.getPrice());
        payment.setStatus(status);
        payment.setCreatedAt(at("2026-11-20T09:00:00Z"));
        payment.getBookings().add(booking);
        payments.save(payment);
    }

    private void refund(Booking booking, Instant createdAt, String amount, RefundStatus status) {
        Refund refund = new Refund();
        refund.setBooking(booking);
        refund.setPayment(payments.findFirstByBookingsIdAndStatus(booking.getId(), PaymentStatus.SUCCEEDED)
                .orElseThrow());
        refund.setAmount(new BigDecimal(amount));
        refund.setPercent(new BigDecimal(amount).multiply(BigDecimal.valueOf(100))
                .divide(booking.getPrice(), 0, RoundingMode.DOWN).intValue());
        refund.setStatus(status);
        refund.setCreatedAt(createdAt);
        refunds.save(refund);
    }
}
