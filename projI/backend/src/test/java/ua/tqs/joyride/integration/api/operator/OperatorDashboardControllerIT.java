package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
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
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of the operator's dashboard (SCRUM-69): {@code GET /api/v1/company/dashboard}, with the optional
 * {@code hubId} (AC12) and {@code includeRetired} (AC5, AC6; false by default) parameters. Real vehicles, trips,
 * bookings and tickets in PostgreSQL. "Now" is 2026-12-01 10:00 UTC (10:00 in the platform's time zone, GMT in winter),
 * so today runs from 00:00Z to 24:00Z.
 * <p>
 * The answer: {@code vehicleCounts} (every vehicle state, also those with no vehicle), {@code vehicles} (by code),
 * {@code todayTrips} (every state) and {@code futureTrips} (SCHEDULED only), both by scheduled start, and
 * {@code tickets} (OPEN, ASSIGNED and IN_PROGRESS, by SLA deadline).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class,
    OperatorDashboardControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same codes and titles in several tests read better inline
class OperatorDashboardControllerIT {

    private static final String DASHBOARD = "/api/v1/company/dashboard";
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
    private DriverRepository drivers;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private MaintenanceTicketRepository tickets;

    @Autowired
    private MaintenanceTicketStatusRepository ticketStatuses;

    private Company companyA;
    private Company companyB;
    private Hub harbour;
    private Hub station;
    private Hub hubOfB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        harbour = hub(companyA, "Harbour");
        station = hub(companyA, "Station");
        hubOfB = hub(companyB, "Other Hub");
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        // Children before parents, for the foreign keys; a driver's licence categories go with the driver
        for (String table : List.of("booking", "maintenance_ticket", "trip", "vehicle", "driver", "hub", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC1, AC2: who sees what -----

    @Nested
    class Access {

        @Test
        void answersEverySectionEvenWhenThereIsNothingToShow() { // AC1, AC14
            dashboard().then().statusCode(200)
                .body("vehicles", empty())
                .body("todayTrips", empty())
                .body("futureTrips", empty())
                .body("tickets", empty())
                .body("vehicleCounts.AVAILABLE", equalTo(0))
                .body("vehicleCounts.RESERVED", equalTo(0))
                .body("vehicleCounts.IN_USE", equalTo(0))
                .body("vehicleCounts.UNDER_MAINTENANCE", equalTo(0))
                .body("vehicleCounts.INACTIVE", equalTo(0))
                .body("vehicleCounts.RETIRED", equalTo(0));
        }

        @Test
        void showsOnlyMyCompanysData() { // AC1
            Vehicle mine = vehicle(companyA, harbour, "MINE-01", VehicleState.AVAILABLE);
            Vehicle theirs = vehicle(companyB, hubOfB, "THEIRS-01", VehicleState.AVAILABLE);
            trip(companyA, harbour, "My trip", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, mine, null);
            trip(companyB, hubOfB, "Their trip", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, theirs, null);
            trip(companyB, hubOfB, "Their future trip", at("2026-12-03T15:00:00Z"), TripState.SCHEDULED, theirs,
                null);
            ticket(mine, "My ticket", MaintenanceTicketState.OPEN, at("2026-12-01T14:00:00Z"));
            ticket(theirs, "Their ticket", MaintenanceTicketState.OPEN, at("2026-12-01T14:00:00Z"));

            dashboard().then().statusCode(200)
                .body("vehicles.code", contains("MINE-01"))
                .body("vehicleCounts.AVAILABLE", equalTo(1))
                .body("todayTrips.title", contains("My trip"))
                .body("futureTrips", empty())
                .body("tickets.title", contains("My ticket"));
        }

        @Test
        void refusesATourist() { // AC2
            vehicle(companyA, harbour, "MINE-01", VehicleState.AVAILABLE);
            currentUser.logInAsTourist(UUID.randomUUID());

            dashboard().then().statusCode(403)
                .body("vehicles", nullValue());
        }

        @Test
        void refusesARequestWithoutAToken() { // AC2
            RestAssured.requestSpecification = null;

            dashboard().then().statusCode(401);
        }
    }

    // ----- AC3 to AC6: vehicles -----

    @Nested
    class Vehicles {

        @Test
        void countsTheVehiclesInEachState() { // AC3
            vehicle(companyA, harbour, "AV-01", VehicleState.AVAILABLE);
            vehicle(companyA, harbour, "AV-02", VehicleState.AVAILABLE);
            vehicle(companyA, harbour, "RS-01", VehicleState.RESERVED);
            vehicle(companyA, station, "IU-01", VehicleState.IN_USE);
            vehicle(companyA, station, "MT-01", VehicleState.UNDER_MAINTENANCE);
            vehicle(companyA, station, "IN-01", VehicleState.INACTIVE);
            vehicle(companyA, station, "RT-01", VehicleState.RETIRED);
            vehicle(companyA, station, "RT-02", VehicleState.RETIRED);

            dashboard().then().statusCode(200)
                .body("vehicleCounts.AVAILABLE", equalTo(2))
                .body("vehicleCounts.RESERVED", equalTo(1))
                .body("vehicleCounts.IN_USE", equalTo(1))
                .body("vehicleCounts.UNDER_MAINTENANCE", equalTo(1))
                .body("vehicleCounts.INACTIVE", equalTo(1))
                .body("vehicleCounts.RETIRED", equalTo(2)); // AC5 hides them from the list, not from the counts
        }

        @Test
        void listsEachVehicleWithItsDetailsByCode() { // AC4
            Vehicle tuktuk = vehicle(companyA, station, "TUK-02", VehicleState.RESERVED);
            tuktuk.setType(vehicleTypes.findByType(VehicleCategory.TUKTUK).orElseThrow());
            tuktuk.setEnergyLevel(new BigDecimal("42.50"));
            tuktuk.setLastTelemetryAt(at("2026-12-01T09:55:00Z"));
            vehicles.save(tuktuk);
            Vehicle boat = vehicle(companyA, harbour, "BOAT-01", VehicleState.AVAILABLE);
            boat.setLastTelemetryAt(null); // no telemetry yet: the simulator is not built
            vehicles.save(boat);

            dashboard().then().statusCode(200)
                .body("vehicles.code", contains("BOAT-01", "TUK-02"))
                .body("vehicles[1].id", equalTo(tuktuk.getId().toString()))
                .body("vehicles[1].type", equalTo("TUKTUK"))
                .body("vehicles[1].state", equalTo("RESERVED"))
                .body("vehicles[1].hubId", equalTo(station.getId().toString()))
                .body("vehicles[1].hubName", equalTo("Station"))
                .body("vehicles[1].energyLevel", equalTo(42.5f))
                .body("vehicles[1].lastTelemetryAt", equalTo("2026-12-01T09:55:00Z"))
                .body("vehicles[0].type", equalTo("MOLICEIRO"))
                .body("vehicles[0].hubName", equalTo("Harbour"))
                .body("vehicles[0].lastTelemetryAt", nullValue());
        }

        @Test
        void hidesRetiredVehiclesByDefault() { // AC5
            vehicle(companyA, harbour, "AV-01", VehicleState.AVAILABLE);
            vehicle(companyA, harbour, "RT-01", VehicleState.RETIRED);

            dashboard().then().statusCode(200)
                .body("vehicles.code", contains("AV-01"));
        }

        @Test
        void showsRetiredVehiclesWhenAsked() { // AC6
            vehicle(companyA, harbour, "AV-01", VehicleState.AVAILABLE);
            vehicle(companyA, harbour, "RT-01", VehicleState.RETIRED);

            given().queryParam("includeRetired", true).when().get(DASHBOARD).then().statusCode(200)
                .body("vehicles.code", contains("AV-01", "RT-01"))
                .body("vehicles[1].state", equalTo("RETIRED"));
        }
    }

    // ----- AC7 to AC9: trips -----

    @Nested
    class Trips {

        private Vehicle boat;
        private Driver ana;

        @BeforeEach
        void setUpFleet() {
            boat = vehicle(companyA, harbour, "BOAT-01", VehicleState.RESERVED);
            ana = driver(companyA, "Ana", "Sample");
        }

        @Test
        void listsTodaysTripsInEveryStateByScheduledStart() { // AC7
            trip(companyA, harbour, "Evening", at("2026-12-01T18:00:00Z"), TripState.SCHEDULED, boat, ana);
            trip(companyA, harbour, "Dawn", at("2026-12-01T00:00:00Z"), TripState.COMPLETED, boat, ana);
            trip(companyA, harbour, "Morning", at("2026-12-01T09:00:00Z"), TripState.IN_PROGRESS, boat, ana);
            trip(companyA, harbour, "Noon", at("2026-12-01T12:00:00Z"), TripState.CANCELLED, null, null);
            trip(companyA, harbour, "Late night", at("2026-12-01T23:59:00Z"), TripState.SCHEDULED, boat, ana);
            trip(companyA, harbour, "Yesterday", at("2026-11-30T23:59:00Z"), TripState.COMPLETED, boat, ana);
            trip(companyA, harbour, "Tomorrow", at("2026-12-02T00:00:00Z"), TripState.SCHEDULED, boat, ana);

            dashboard().then().statusCode(200)
                .body("todayTrips.title", contains("Dawn", "Morning", "Noon", "Evening", "Late night"))
                .body("todayTrips.state", contains("COMPLETED", "IN_PROGRESS", "CANCELLED", "SCHEDULED",
                    "SCHEDULED"));
        }

        @Test
        void showsEachTripsScheduleSeatsVehicleAndDriver() { // AC7, AC8
            Trip trip = trip(companyA, harbour, "Salt pans", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, boat,
                ana);

            dashboard().then().statusCode(200)
                .body("todayTrips[0].id", equalTo(trip.getId().toString()))
                .body("todayTrips[0].title", equalTo("Salt pans"))
                .body("todayTrips[0].scheduledStart", equalTo("2026-12-01T15:00:00Z"))
                .body("todayTrips[0].scheduledEnd", equalTo("2026-12-01T16:00:00Z"))
                .body("todayTrips[0].state", equalTo("SCHEDULED"))
                .body("todayTrips[0].capacity", equalTo(20))
                .body("todayTrips[0].bookedSeats", equalTo(0))
                .body("todayTrips[0].vehicleId", equalTo(boat.getId().toString()))
                .body("todayTrips[0].vehicleCode", equalTo("BOAT-01"))
                .body("todayTrips[0].driverId", equalTo(ana.getId().toString()))
                .body("todayTrips[0].driverName", equalTo("Ana Sample"))
                .body("todayTrips[0].hubId", equalTo(harbour.getId().toString()))
                .body("todayTrips[0].hubName", equalTo("Harbour"))
                .body("todayTrips[0].missingVehicle", equalTo(false))
                .body("todayTrips[0].missingDriver", equalTo(false));
        }

        @Test
        void countsTheSeatsThatAreBookedOrStillHeld() { // AC7
            Trip trip = trip(companyA, harbour, "Salt pans", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, boat,
                ana);
            booking(trip, 2, "CONFIRMED", NOW.minus(2, ChronoUnit.DAYS));
            booking(trip, 1, "PENDING_PAYMENT", NOW.minus(5, ChronoUnit.MINUTES)); // still within its 15 minutes
            booking(trip, 4, "PENDING_PAYMENT", NOW.minus(20, ChronoUnit.MINUTES)); // its hold is over (BR15)
            booking(trip, 3, "CANCELLED", NOW.minus(1, ChronoUnit.DAYS));
            booking(trip, 5, "EXPIRED", NOW.minus(1, ChronoUnit.DAYS));

            dashboard().then().statusCode(200)
                .body("todayTrips[0].bookedSeats", equalTo(3));
        }

        @Test
        void countsTheSeatsOfACompletedTrip() { // AC7: its paid bookings are COMPLETED
            Trip trip = trip(companyA, harbour, "Dawn", at("2026-12-01T06:00:00Z"), TripState.COMPLETED, boat, ana);
            booking(trip, 6, "COMPLETED", NOW.minus(2, ChronoUnit.DAYS));

            dashboard().then().statusCode(200)
                .body("todayTrips[0].bookedSeats", equalTo(6));
        }

        @Test
        void listsOnlyScheduledFutureTripsByScheduledStart() { // AC8
            trip(companyA, harbour, "Next week", at("2026-12-08T10:00:00Z"), TripState.SCHEDULED, boat, ana);
            trip(companyA, harbour, "Tomorrow", at("2026-12-02T00:00:00Z"), TripState.SCHEDULED, boat, ana);
            trip(companyA, harbour, "Next year", at("2027-05-01T10:00:00Z"), TripState.SCHEDULED, null, null);
            trip(companyA, harbour, "Cancelled later", at("2026-12-03T10:00:00Z"), TripState.CANCELLED, null, null);
            trip(companyA, harbour, "Today", at("2026-12-01T20:00:00Z"), TripState.SCHEDULED, boat, ana);

            dashboard().then().statusCode(200)
                .body("futureTrips.title", contains("Tomorrow", "Next week", "Next year"))
                .body("futureTrips.title", not(hasItem("Today")));
        }

        @Test
        void flagsScheduledTripsMissingAVehicleADriverOrBoth() { // AC9
            trip(companyA, harbour, "No vehicle", at("2026-12-01T12:00:00Z"), TripState.SCHEDULED, null, ana);
            trip(companyA, harbour, "No driver", at("2026-12-01T13:00:00Z"), TripState.SCHEDULED, boat, null);
            trip(companyA, harbour, "Nothing", at("2026-12-04T10:00:00Z"), TripState.SCHEDULED, null, null);
            trip(companyA, harbour, "Cancelled", at("2026-12-01T14:00:00Z"), TripState.CANCELLED, null, null);

            dashboard().then().statusCode(200)
                .body("todayTrips.title", contains("No vehicle", "No driver", "Cancelled"))
                .body("todayTrips.missingVehicle", contains(true, false, false))
                .body("todayTrips.missingDriver", contains(false, true, false))
                .body("todayTrips[0].vehicleCode", nullValue())
                .body("todayTrips[1].driverName", nullValue())
                .body("futureTrips[0].missingVehicle", equalTo(true))
                .body("futureTrips[0].missingDriver", equalTo(true));
        }
    }

    // ----- AC10, AC11: tickets -----

    @Nested
    class Tickets {

        private Vehicle boat;

        @BeforeEach
        void setUpVehicle() {
            boat = vehicle(companyA, harbour, "BOAT-01", VehicleState.UNDER_MAINTENANCE);
        }

        @Test
        void listsOnlyActiveTicketsBySlaDeadline() { // AC10
            ticket(boat, "Later", MaintenanceTicketState.IN_PROGRESS, at("2026-12-03T10:00:00Z"));
            ticket(boat, "Sooner", MaintenanceTicketState.OPEN, at("2026-12-01T14:00:00Z"));
            ticket(boat, "Middle", MaintenanceTicketState.ASSIGNED, at("2026-12-02T10:00:00Z"));
            ticket(boat, "Done", MaintenanceTicketState.CLOSED, at("2026-12-01T12:00:00Z"));
            ticket(boat, "Duplicate", MaintenanceTicketState.CANCELLED, at("2026-12-01T12:00:00Z"));

            dashboard().then().statusCode(200)
                .body("tickets.title", contains("Sooner", "Middle", "Later"))
                .body("tickets.state", contains("OPEN", "ASSIGNED", "IN_PROGRESS"))
                .body("tickets.assigned", contains(false, true, true));
        }

        @Test
        void showsEachTicketsVehicleAndDeadline() { // AC10
            MaintenanceTicket ticket = ticket(boat, "Flat tyre", MaintenanceTicketState.OPEN,
                at("2026-12-01T14:00:00Z"));

            dashboard().then().statusCode(200)
                .body("tickets[0].id", equalTo(ticket.getId().toString()))
                .body("tickets[0].title", equalTo("Flat tyre"))
                .body("tickets[0].vehicleId", equalTo(boat.getId().toString()))
                .body("tickets[0].vehicleCode", equalTo("BOAT-01"))
                .body("tickets[0].state", equalTo("OPEN"))
                .body("tickets[0].assigned", equalTo(false))
                .body("tickets[0].priority", equalTo("HIGH"))
                .body("tickets[0].slaDeadline", equalTo("2026-12-01T14:00:00Z"))
                .body("tickets[0].overdue", equalTo(false));
        }

        @Test
        void marksTicketsPastTheirDeadlineAsOverdue() { // AC11, BR30
            ticket(boat, "Past", MaintenanceTicketState.OPEN, at("2026-12-01T09:59:59Z"));
            ticket(boat, "Exactly now", MaintenanceTicketState.ASSIGNED, NOW);
            ticket(boat, "Ahead", MaintenanceTicketState.IN_PROGRESS, at("2026-12-01T10:00:01Z"));

            dashboard().then().statusCode(200)
                .body("tickets.title", contains("Past", "Exactly now", "Ahead"))
                .body("tickets.overdue", contains(true, false, false));
        }
    }

    // ----- AC12: hub filter -----

    @Nested
    class HubFilter {

        @Test
        void showsOnlyTheDataOfTheChosenHub() { // AC12
            Vehicle atHarbour = vehicle(companyA, harbour, "HAR-01", VehicleState.AVAILABLE);
            Vehicle atStation = vehicle(companyA, station, "STA-01", VehicleState.UNDER_MAINTENANCE);
            vehicle(companyA, station, "STA-02", VehicleState.AVAILABLE);
            trip(companyA, harbour, "From the harbour", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, atHarbour,
                null);
            trip(companyA, station, "From the station", at("2026-12-01T16:00:00Z"), TripState.SCHEDULED, null, null);
            trip(companyA, harbour, "Harbour, later", at("2026-12-05T10:00:00Z"), TripState.SCHEDULED, null, null);
            trip(companyA, station, "Station, later", at("2026-12-05T11:00:00Z"), TripState.SCHEDULED, null, null);
            ticket(atHarbour, "Harbour ticket", MaintenanceTicketState.OPEN, at("2026-12-01T14:00:00Z"));
            ticket(atStation, "Station ticket", MaintenanceTicketState.OPEN, at("2026-12-01T15:00:00Z"));

            given().queryParam("hubId", station.getId()).when().get(DASHBOARD).then().statusCode(200)
                .body("vehicles.code", contains("STA-01", "STA-02"))
                .body("vehicleCounts.AVAILABLE", equalTo(1))
                .body("vehicleCounts.UNDER_MAINTENANCE", equalTo(1))
                .body("todayTrips.title", contains("From the station"))
                .body("futureTrips.title", contains("Station, later"))
                .body("tickets.title", contains("Station ticket"));
        }

        @Test
        void showsEveryHubWithoutAFilter() { // AC12
            vehicle(companyA, harbour, "HAR-01", VehicleState.AVAILABLE);
            vehicle(companyA, station, "STA-01", VehicleState.AVAILABLE);

            dashboard().then().statusCode(200)
                .body("vehicles.code", contains("HAR-01", "STA-01"));
        }

        @Test
        void refusesAHubOfAnotherCompany() { // AC1: only my company's data
            vehicle(companyB, hubOfB, "THEIRS-01", VehicleState.AVAILABLE);

            given().queryParam("hubId", hubOfB.getId()).when().get(DASHBOARD).then().statusCode(403)
                .body("vehicles", nullValue());
        }

        @Test
        void refusesAHubThatDoesNotExist() {
            given().queryParam("hubId", UUID.randomUUID()).when().get(DASHBOARD).then().statusCode(404);
        }
    }

    // ----- AC13: a snapshot -----

    @Test
    void answersTheDataAsItIsWhenAsked() { // AC13: the web UI keeps it until the operator refreshes
        Vehicle boat = vehicle(companyA, harbour, "BOAT-01", VehicleState.AVAILABLE);
        dashboard().then().body("vehicles[0].state", equalTo("AVAILABLE"));

        boat.setStatus(vehicleStatuses.findByStatus(VehicleState.INACTIVE).orElseThrow());
        vehicles.save(boat);

        dashboard().then().body("vehicles[0].state", equalTo("INACTIVE"));
    }

    // ----- helpers -----

    private static Response dashboard() {
        return given().when().get(DASHBOARD);
    }

    private static Instant at(String instant) {
        return Instant.parse(instant);
    }

    private Hub hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        return hubs.save(hub);
    }

    private Vehicle vehicle(Company company, Hub hub, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicles.save(vehicle);
    }

    private Driver driver(Company company, String firstName, String lastName) {
        Driver driver = TestData.driverWithUniqueLicence(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.D));
        return drivers.save(driver);
    }

    /** A one-hour trip; a null vehicle or driver is not assigned. */
    private Trip trip(Company company, Hub hub, String title, Instant start, TripState state, Vehicle vehicle,
            Driver driver) {
        Trip created = TestData.trip(company, hub, vehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(start.plus(1, ChronoUnit.HOURS));
        created.setDriver(driver);
        created.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trips.save(created);
    }

    /** A booking with no tourist: the dashboard only counts its seats. */
    private void booking(Trip trip, int seats, String state, Instant createdAt) {
        jdbc.update("""
                insert into booking (id, seats, price, status_id, trip_id, created_at, expires_at)
                values (?, ?, 15.00, (select id from booking_status where status = ?), ?, ?, ?)
                """, UUID.randomUUID(), seats, state, trip.getId(), Timestamp.from(createdAt),
                Timestamp.from(createdAt.plus(15, ChronoUnit.MINUTES)));
    }

    private MaintenanceTicket ticket(Vehicle vehicle, String title, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle(title);
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(deadline.minus(4, ChronoUnit.HOURS));
        ticket.setSlaDeadline(deadline);
        ticket.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        return tickets.save(ticket);
    }
}
