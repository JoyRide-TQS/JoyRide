package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;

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

/**
 * Steps of revenue_dashboard.feature (SCRUM-72). They save trips, paid bookings, their payments with each company's
 * part ({@code payment_alloc}, as Stripe's confirmation records it) and refunds directly, and read the revenue through
 * the REST API, like the web UI does.
 * <p>
 * {@code GET /api/v1/companies/{companyId}/revenue} (optional {@code from} and {@code to}) answers {@code from},
 * {@code to}, {@code total}, {@code days} ({@code day}, {@code received}, {@code refunded}, {@code revenue}),
 * {@code trips} ({@code title}, {@code departure}, {@code arrival}, {@code scheduledStart}, {@code revenue}) and
 * {@code vehicles} ({@code code}, {@code type}, {@code revenue}).
 * <p>
 * A day without a time is paid at noon in Lisbon. Saved trips, vehicles and hubs are deleted by
 * {@link CommonSteps#tearDown()}; the payments, refunds and bookings by {@link #deletePayments()}, before it.
 */
public class RevenueSteps {

    private static final DateTimeFormatter HOURS_AND_MINUTES = DateTimeFormatter.ofPattern("HH:mm");
    private static final LocalTime NOON = LocalTime.NOON;

    private final CommonSteps common;
    private final JdbcTemplate jdbc;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final VehicleTypeRepository vehicleTypes;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final BookingRepository bookings;
    private final BookingStatusRepository bookingStatuses;
    private final PaymentRepository payments;
    private final PaymentAllocRepository allocations;
    private final RefundRepository refunds;

    private final Map<String, Trip> tripsByTitle = new HashMap<>();
    private final Map<String, Vehicle> vehiclesByCode = new HashMap<>();
    /** The last booking paid, which "it was refunded" refers to. */
    private Booking lastPaid;
    private Payment lastPayment;

    @SuppressWarnings("java:S107") // one repository per table the scenarios set up
    public RevenueSteps(CommonSteps common, JdbcTemplate jdbc, HubRepository hubs, VehicleRepository vehicles,
            VehicleStatusRepository vehicleStatuses, VehicleTypeRepository vehicleTypes, TripRepository trips,
            TripStatusRepository tripStatuses, BookingRepository bookings, BookingStatusRepository bookingStatuses,
            PaymentRepository payments, PaymentAllocRepository allocations, RefundRepository refunds) {
        this.common = common;
        this.jdbc = jdbc;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.vehicleTypes = vehicleTypes;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.bookings = bookings;
        this.bookingStatuses = bookingStatuses;
        this.payments = payments;
        this.allocations = allocations;
        this.refunds = refunds;
    }

    /** Runs before {@link CommonSteps#tearDown()} (a higher order runs first), which deletes the trips. */
    @After(value = "@SCRUM-72", order = 20000)
    public void deletePayments() {
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from booking");
    }

    // ----- Given -----

    @Given("my company runs these trips:")
    public void myCompanyRunsTheseTrips(List<Map<String, String>> rows) {
        Company company = common.loggedInCompany();
        Hub hub = hubs.save(TestData.hub(company, null));
        for (Map<String, String> row : rows) {
            Vehicle vehicle = vehiclesByCode.computeIfAbsent(row.get("vehicle"),
                code -> vehicle(company, hub, code, VehicleCategory.valueOf(row.get("type"))));
            trip(company, hub, vehicle, row.get("trip"), row.get("from"), row.get("to"),
                Instant.parse(row.get("start")));
        }
    }

    @Given("the company {string} runs the trip {string} with the vehicle {string}")
    public void theCompanyRunsTheTrip(String name, String title, String code) {
        Company other = common.company(name);
        Hub hub = hubs.save(TestData.hub(other, null));
        Vehicle vehicle = vehicle(other, hub, code, VehicleCategory.MOLICEIRO);
        trip(other, hub, vehicle, title, "Canal Central", "Costa Nova", Instant.parse("2026-11-25T12:00:00Z"));
    }

    @Given("a booking of {bigdecimal}€ for {string} was paid on {string}")
    public void aBookingWasPaidOn(BigDecimal price, String title, String day) {
        payTogether(lisbon(day, NOON), List.of(tripsByTitle.get(title)), List.of(price));
    }

    @Given("a booking of {bigdecimal}€ for {string} was paid on {string} at {string} Lisbon time")
    public void aBookingWasPaidAt(BigDecimal price, String title, String day, String time) {
        payTogether(lisbon(day, LocalTime.parse(time)), List.of(tripsByTitle.get(title)), List.of(price));
    }

    @Given("it was refunded {bigdecimal}€ on {string}")
    public void itWasRefunded(BigDecimal amount, String day) {
        Refund refund = new Refund();
        refund.setBooking(lastPaid);
        refund.setPayment(lastPayment);
        refund.setAmount(amount);
        refund.setPercent(amount.multiply(BigDecimal.valueOf(100)).divide(lastPaid.getPrice(), 0,
            RoundingMode.DOWN).intValue());
        refund.setStatus(RefundStatus.SUCCEEDED);
        refund.setCreatedAt(lisbon(day, NOON));
        refunds.save(refund);
    }

    /** PENDING_PAYMENT: waiting for Stripe; EXPIRED: paid too late, so the payment was given back whole (BR15). */
    @Given("an unpaid booking of {bigdecimal}€ for {string} is {word}")
    public void anUnpaidBooking(BigDecimal price, String title, String state) {
        BookingState bookingState = BookingState.valueOf(state);
        Instant createdAt = Instant.parse("2026-11-20T09:00:00Z");
        Booking booking = booking(tripsByTitle.get(title), bookingState, price, createdAt);
        Payment payment = new Payment();
        payment.setAmount(price);
        payment.setStatus(bookingState == BookingState.EXPIRED ? PaymentStatus.REFUNDED : PaymentStatus.PENDING);
        payment.setCreatedAt(createdAt);
        payment.getBookings().add(booking);
        payments.save(payment);
    }

    @Given("a tourist paid on {string} one itinerary of:")
    public void aTouristPaidOneItinerary(String day, List<Map<String, String>> rows) {
        payTogether(lisbon(day, NOON),
            rows.stream().map(row -> tripsByTitle.get(row.get("trip"))).toList(),
            rows.stream().map(row -> new BigDecimal(row.get("price"))).toList());
    }

    // ----- When -----

    @When("I open the revenue dashboard")
    public void iOpenTheRevenueDashboard() {
        common.setResponse(given().when().get(path(common.loggedInCompany().getId())));
    }

    @When("I open the revenue dashboard from {string} to {string}")
    public void iOpenTheRevenueDashboardFromTo(String from, String to) {
        common.setResponse(given().queryParam("from", from).queryParam("to", to)
            .when().get(path(common.loggedInCompany().getId())));
    }

    @When("I request the revenue of {string} through the API")
    public void iRequestTheRevenueOf(String name) {
        common.setResponse(given().when().get(path(common.company(name).getId())));
    }

    // ----- Then -----

    @Then("the revenue by day is:")
    public void theRevenueByDayIs(List<Map<String, String>> expected) {
        List<Map<String, Object>> days = ok().path("days");
        assertThat(days).hasSameSizeAs(expected);
        for (int i = 0; i < expected.size(); i++) {
            Map<String, String> row = expected.get(i);
            Map<String, Object> day = days.get(i);
            assertThat(day).containsEntry("day", row.get("day"));
            for (String column : List.of("received", "refunded", "revenue")) {
                if (row.containsKey(column)) {
                    assertThat(money(day.get(column))).as(row.get("day") + " " + column)
                        .isEqualByComparingTo(row.get(column));
                }
            }
        }
    }

    @Then("the revenue by trip is:")
    public void theRevenueByTripIs(List<Map<String, String>> expected) {
        List<Map<String, Object>> found = ok().path("trips");
        assertThat(found).extracting(trip -> trip.get("title"))
            .containsExactlyElementsOf(expected.stream().map(row -> row.get("trip")).toList());
        for (int i = 0; i < expected.size(); i++) {
            Map<String, String> row = expected.get(i);
            Map<String, Object> trip = found.get(i);
            assertThat(money(trip.get("revenue"))).as(row.get("trip")).isEqualByComparingTo(row.get("revenue"));
            if (row.containsKey("from")) {
                ZonedDateTime start = Instant.parse((String) trip.get("scheduledStart"))
                    .atZone(ClockConfig.PLATFORM_ZONE);
                assertThat(trip).containsEntry("departure", row.get("from")).containsEntry("arrival", row.get("to"));
                assertThat(start.toLocalDate()).isEqualTo(LocalDate.parse(row.get("date")));
                assertThat(start.format(HOURS_AND_MINUTES)).isEqualTo(row.get("departure"));
            }
        }
    }

    @Then("the revenue by vehicle is:")
    public void theRevenueByVehicleIs(List<Map<String, String>> expected) {
        List<Map<String, Object>> found = ok().path("vehicles");
        assertThat(found).extracting(vehicle -> vehicle.get("code"))
            .containsExactlyElementsOf(expected.stream().map(row -> row.get("vehicle")).toList());
        for (int i = 0; i < expected.size(); i++) {
            Map<String, String> row = expected.get(i);
            Map<String, Object> vehicle = found.get(i);
            assertThat(money(vehicle.get("revenue"))).as(row.get("vehicle")).isEqualByComparingTo(row.get("revenue"));
            if (row.containsKey("type")) {
                assertThat(vehicle).containsEntry("type", row.get("type"));
            }
        }
    }

    @Then("the total revenue is {bigdecimal}€")
    public void theTotalRevenueIs(BigDecimal total) {
        assertThat(money(ok().path("total"))).isEqualByComparingTo(total);
    }

    @Then("the period shown is from {string} to {string}")
    public void thePeriodShownIs(String from, String to) {
        Response response = ok();
        assertThat(response.<String>path("from")).isEqualTo(from);
        assertThat(response.<String>path("to")).isEqualTo(to);
    }

    /** The web UI shows its "no revenue" message when the period has no day with money. */
    @Then("there is no revenue for that period")
    public void thereIsNoRevenueForThatPeriod() {
        Response response = ok();
        assertThat(response.<List<Object>>path("days")).isEmpty();
        assertThat(response.<List<Object>>path("trips")).isEmpty();
        assertThat(response.<List<Object>>path("vehicles")).isEmpty();
    }

    @Then("no revenue is shown")
    public void noRevenueIsShown() {
        assertThat(common.response().<Object>path("total")).isNull();
        assertThat(common.response().<Object>path("trips")).isNull();
    }

    // ----- helpers -----

    private Response ok() {
        Response response = common.response();
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response;
    }

    private static String path(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/revenue";
    }

    private static BigDecimal money(Object value) {
        return new BigDecimal(String.valueOf(value));
    }

    private static Instant lisbon(String day, LocalTime time) {
        return LocalDate.parse(day).atTime(time).atZone(ClockConfig.PLATFORM_ZONE).toInstant();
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

    private void trip(Company company, Hub hub, Vehicle vehicle, String title, String from, String to,
            Instant start) {
        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setTitle(title);
        trip.setRoute("{\"stops\": [{\"name\": \"%s\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            .formatted(from) + "{\"name\": \"%s\", \"lat\": 40.6119, \"lon\": -8.7517}]}".formatted(to));
        trip.setScheduledStart(start);
        trip.setScheduledEnd(start.plus(1, ChronoUnit.HOURS));
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        tripsByTitle.put(title, trips.save(trip));
    }

    private Booking booking(Trip trip, BookingState state, BigDecimal price, Instant createdAt) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(price);
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(createdAt);
        return bookings.save(booking);
    }

    /** One payment, confirmed by Stripe at this instant, of a booking of each trip, split by company (BR25). */
    private void payTogether(Instant confirmedAt, List<Trip> paidTrips, List<BigDecimal> prices) {
        Instant createdAt = confirmedAt.minus(2, ChronoUnit.MINUTES);
        List<Booking> paid = new ArrayList<>();
        for (int i = 0; i < paidTrips.size(); i++) {
            paid.add(booking(paidTrips.get(i), BookingState.CONFIRMED, prices.get(i), createdAt));
        }
        Payment payment = new Payment();
        payment.setAmount(prices.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setCreatedAt(createdAt);
        payment.setConfirmedAt(confirmedAt);
        payment.getBookings().addAll(paid);
        lastPayment = payments.save(payment);
        allocations.saveAll(PaymentSplit.allocate(lastPayment, paid));
        lastPaid = paid.get(paid.size() - 1);
    }
}
