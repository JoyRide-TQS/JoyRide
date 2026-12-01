package ua.tqs.joyride.integration.api.operator;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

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
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.MutableClock;

/**
 * REST API of the revenue dashboard (SCRUM-72): {@code GET /api/v1/companies/{companyId}/revenue}. Pure calculations
 * are unit-tested in {@code RevenueRulesTest}; here we verify the real SQL queries, Lisbon timezone day boundaries,
 * itinerary splits, period filters, error mapping and security.
 */
@ApiIntegrationTest
@Transactional
class RevenueControllerIT {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private MutableClock clock;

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
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        harbour = hubs.save(TestData.hub(companyA, null));
        hubOfB = hubs.save(TestData.hub(companyB, null));
        boat = vehicle(companyA, harbour, "BOAT-01", VehicleCategory.MOLICEIRO);
        tuktuk = vehicle(companyA, harbour, "TUK-01", VehicleCategory.TUKTUK);
        vehicleOfB = vehicle(companyB, hubOfB, "THEIRS-01", VehicleCategory.MOLICEIRO);
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void returnsZeroAndEmptyListsWhenThereIsNoRevenue() throws Exception {
        mvc.perform(fixtures.as(operatorA, get(path(companyA.getId()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.from").value("2026-11-02"))
            .andExpect(jsonPath("$.to").value("2026-12-01"))
            .andExpect(jsonPath("$.total").value(0))
            .andExpect(jsonPath("$.days", empty()))
            .andExpect(jsonPath("$.trips", empty()))
            .andExpect(jsonPath("$.vehicles", empty()));
    }

    @Test
    void aggregatesConfirmedPaymentsItinerarySharesAndRefundsOverDefault30Days() throws Exception {
        Trip canal = trip(companyA, harbour, boat, "Canal tour", at("2026-11-25T10:00:00Z"));
        Trip tuk = trip(companyA, harbour, tuktuk, "Old town", at("2026-11-25T14:00:00Z"));
        Trip theirs = trip(companyB, hubOfB, vehicleOfB, "Their tour", at("2026-11-25T17:00:00Z"));

        pay(at("2026-11-01T23:59:00Z"), canal, "11.00"); // 31 days ago: outside default window
        Booking first = pay(at("2026-11-20T09:00:00Z"), canal, "20.00");
        payTogether(at("2026-11-20T10:00:00Z"), List.of(canal, tuk, theirs), List.of("12.00", "25.00", "30.00"));
        refund(first, at("2026-11-21T10:00:00Z"), "10.00", RefundStatus.PENDING);
        unconfirmedPayment(canal, BookingState.PENDING_PAYMENT, PaymentStatus.PENDING, "99.00");

        mvc.perform(fixtures.as(operatorA, get(path(companyA.getId()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(47.00))
            .andExpect(jsonPath("$.days[*].day", contains("2026-11-20", "2026-11-21")))
            .andExpect(jsonPath("$.days[0].received").value(57.00))
            .andExpect(jsonPath("$.days[1].refunded").value(10.00))
            .andExpect(jsonPath("$.days[1].revenue").value(-10.00))
            .andExpect(jsonPath("$.trips[*].title", contains("Old town", "Canal tour")))
            .andExpect(jsonPath("$.trips[0].departure").value("Canal Central"))
            .andExpect(jsonPath("$.trips[0].arrival").value("Costa Nova"))
            .andExpect(jsonPath("$.trips[0].revenue").value(25.00))
            .andExpect(jsonPath("$.trips[1].revenue").value(22.00))
            .andExpect(jsonPath("$.vehicles[*].code", contains("TUK-01", "BOAT-01")));
    }

    @Test
    void respectsExplicitDatesLisbonSummerDayBoundariesAndVehiclelessTrips() throws Exception {
        Trip canal = trip(companyA, harbour, null, "Withdrawn vehicle", at("2026-07-20T15:00:00Z"));
        pay(at("2026-07-14T22:59:00Z"), canal, "10.00"); // 23:59 Lisbon (14 Jul)
        pay(at("2026-07-14T23:01:00Z"), canal, "12.00"); // 00:01 Lisbon (15 Jul)

        mvc.perform(fixtures.as(operatorA, get(path(companyA.getId()))
                .param("from", "2026-07-15").param("to", "2026-07-15")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(12.00))
            .andExpect(jsonPath("$.days[*].day", contains("2026-07-15")))
            .andExpect(jsonPath("$.trips[0].vehicleCode").value(nullValue()))
            .andExpect(jsonPath("$.vehicles[0].vehicleId").value(nullValue()));
    }

    @Test
    void refusesInvalidPeriodParameters() throws Exception {
        mvc.perform(fixtures.as(operatorA, get(path(companyA.getId()))
                .param("from", "2026-11-13").param("to", "2026-11-12")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("start date")));

        mvc.perform(fixtures.as(operatorA, get(path(companyA.getId())).param("from", "10/11/2026")))
            .andExpect(status().isBadRequest());
    }

    @Test
    void enforcesCompanyOwnershipAndOperatorRole() throws Exception {
        mvc.perform(get(path(companyA.getId()))).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(path(companyA.getId())))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(operatorA, get(path(companyB.getId()))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.total").doesNotExist());
        mvc.perform(fixtures.as(operatorA, get(path(UUID.randomUUID())))).andExpect(status().isForbidden());
    }

    private static String path(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/revenue";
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

    private Booking pay(Instant confirmedAt, Trip trip, String price) {
        return payTogether(confirmedAt, List.of(trip), List.of(price)).getFirst();
    }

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
