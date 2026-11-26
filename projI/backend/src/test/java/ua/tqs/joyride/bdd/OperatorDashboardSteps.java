package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;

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
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;

/**
 * Steps of operator_dashboard.feature (SCRUM-69). They save the company's data directly and read the dashboard through
 * the REST API, like the web UI does.
 * <p>
 * {@code GET /api/v1/company/dashboard} (optional {@code hubId} and {@code includeRetired}, false by default) answers
 * {@code vehicleCounts} (one count per vehicle state, MAINTENANCE being UNDER_MAINTENANCE), {@code vehicles} ({@code
 * code}, {@code type}, {@code state}, {@code hubName}, {@code energyLevel}, {@code lastTelemetryAt}), {@code todayTrips}
 * and {@code futureTrips} ({@code title}, {@code scheduledStart}, {@code scheduledEnd}, {@code state}, {@code
 * bookedSeats}, {@code capacity}, {@code vehicleCode}, {@code driverName}, {@code missingVehicle}, {@code
 * missingDriver}) and {@code tickets} ({@code title}, {@code vehicleCode}, {@code state}, {@code assigned}, {@code
 * slaDeadline}, {@code overdue}).
 * <p>
 * Saved data is deleted by {@link CommonSteps#tearDown()}.
 */
public class OperatorDashboardSteps {

    private static final String DASHBOARD = "/api/v1/company/dashboard";
    private static final List<String> SECTIONS = List.of("vehicleCounts", "vehicles", "todayTrips", "futureTrips",
        "tickets");
    private static final String TRIP_ROUTE = "{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, "
            + "\"lon\": -8.6536}, {\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}";

    private final CommonSteps common;
    private final JdbcTemplate jdbc;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final VehicleTypeRepository vehicleTypes;
    private final DriverRepository drivers;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final MaintenanceTicketRepository tickets;
    private final MaintenanceTicketStatusRepository ticketStatuses;

    private final Map<String, Hub> hubsByName = new HashMap<>();
    private final Map<String, Vehicle> vehiclesByCode = new HashMap<>();
    private final Map<String, Driver> driversByName = new HashMap<>();
    /** Codes and titles of the other company's data, which the dashboard must never show. */
    private final List<String> otherCompanyNames = new ArrayList<>();
    /** The dashboard as the operator first opened it (AC13). */
    private Response openedDashboard;

    @SuppressWarnings("java:S107") // one repository per table the scenarios set up
    public OperatorDashboardSteps(CommonSteps common, JdbcTemplate jdbc, HubRepository hubs,
            VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses, VehicleTypeRepository vehicleTypes,
            DriverRepository drivers, TripRepository trips, TripStatusRepository tripStatuses,
            MaintenanceTicketRepository tickets, MaintenanceTicketStatusRepository ticketStatuses) {
        this.common = common;
        this.jdbc = jdbc;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.vehicleTypes = vehicleTypes;
        this.drivers = drivers;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.tickets = tickets;
        this.ticketStatuses = ticketStatuses;
    }

    /** AC9: what a trip lacks, as the feature names it. */
    @ParameterType("a vehicle and a driver|a vehicle|a driver|nothing")
    public List<Boolean> missing(String text) {
        return switch (text) {
            case "a vehicle and a driver" -> List.of(true, true);
            case "a vehicle" -> List.of(true, false);
            case "a driver" -> List.of(false, true);
            default -> List.of(false, false);
        };
    }

    // ----- Given -----

    @Given("my company has the hubs {string} and {string}")
    public void myCompanyHasTheHubs(String first, String second) {
        hub(common.loggedInCompany(), first);
        hub(common.loggedInCompany(), second);
    }

    @Given("my company has these vehicles:")
    public void myCompanyHasTheseVehicles(List<Map<String, String>> rows) {
        for (Map<String, String> row : rows) {
            Vehicle vehicle = vehicle(common.loggedInCompany(), hubsByName.get(row.get("hub")), row.get("code"),
                VehicleCategory.valueOf(row.get("type")), vehicleState(row.get("state")));
            vehicle.setEnergyLevel(new BigDecimal(row.get("energy")));
            vehicle.setLastTelemetryAt(instantOrNull(row.get("last telemetry")));
            vehiclesByCode.put(vehicle.getCode(), vehicles.save(vehicle));
        }
    }

    @Given("my company has these trips:")
    public void myCompanyHasTheseTrips(List<Map<String, String>> rows) {
        for (Map<String, String> row : rows) {
            TripState state = TripState.valueOf(row.get("state"));
            Trip trip = trip(common.loggedInCompany(), hubsByName.get(row.get("hub")), row.get("title"),
                Instant.parse(row.get("start")), Instant.parse(row.get("end")), state,
                vehicleOrNull(row.get("vehicle")), driverOrNull(row.get("driver")));
            trip.setCapacity(Integer.parseInt(row.get("capacity")));
            trips.save(trip);
            int booked = Integer.parseInt(row.get("booked"));
            if (booked > 0) {
                // A completed trip's paid bookings are COMPLETED (SCRUM-57); before that they are CONFIRMED
                booking(trip, booked, state == TripState.COMPLETED ? "COMPLETED" : "CONFIRMED");
            }
        }
    }

    @Given("my company has these maintenance tickets:")
    public void myCompanyHasTheseMaintenanceTickets(List<Map<String, String>> rows) {
        for (Map<String, String> row : rows) {
            ticket(vehiclesByCode.get(row.get("vehicle")), row.get("title"),
                MaintenanceTicketState.valueOf(row.get("state")), Instant.parse(row.get("SLA deadline")));
        }
    }

    @Given("the company {string} has the vehicle {string}, a trip {string} today and a ticket {string}")
    public void theCompanyHasData(String name, String code, String tripTitle, String ticketTitle) {
        Company other = common.company(name);
        Hub hub = hub(other, name + " Hub");
        Vehicle vehicle = vehicles.save(vehicle(other, hub, code, VehicleCategory.KART,
            VehicleState.UNDER_MAINTENANCE));
        Instant start = Instant.parse("2026-12-01T15:00:00Z");
        trips.save(trip(other, hub, tripTitle, start, start.plus(1, ChronoUnit.HOURS), TripState.SCHEDULED, null,
            null));
        ticket(vehicle, ticketTitle, MaintenanceTicketState.OPEN, start);
        otherCompanyNames.addAll(List.of(name, name + " Hub", code, tripTitle, ticketTitle));
    }

    @Given("I opened the operator dashboard")
    public void iOpenedTheOperatorDashboard() {
        openedDashboard = given().when().get(DASHBOARD);
        assertThat(openedDashboard.statusCode()).isEqualTo(200);
    }

    // ----- When -----

    @When("I open the operator dashboard")
    public void iOpenTheOperatorDashboard() {
        common.setResponse(given().when().get(DASHBOARD));
    }

    @When("I open the operator dashboard with retired vehicles shown")
    public void iOpenTheOperatorDashboardWithRetiredVehiclesShown() {
        common.setResponse(given().queryParam("includeRetired", true).when().get(DASHBOARD));
    }

    @When("I open the operator dashboard for the hub {string}")
    public void iOpenTheOperatorDashboardForTheHub(String hubName) {
        common.setResponse(given().queryParam("hubId", hubsByName.get(hubName).getId()).when().get(DASHBOARD));
    }

    @When("the vehicle {string} changes to {state}")
    public void theVehicleChangesTo(String code, VehicleState state) {
        Vehicle vehicle = vehiclesByCode.get(code);
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicles.save(vehicle);
    }

    // ----- Then -----

    @Then("I see the sections for vehicles, today's trips, future trips and maintenance tickets")
    public void iSeeTheSections() {
        Response dashboard = okDashboard();
        for (String section : SECTIONS) {
            assertThat(dashboard.<Object>path(section)).as(section).isNotNull();
        }
    }

    @Then("I see {string}, {string}, {string} and {string}")
    public void iSee(String vehicleCode, String todayTrip, String futureTrip, String ticket) {
        Response dashboard = okDashboard();
        assertThat(dashboard.<List<String>>path("vehicles.code")).containsExactly(vehicleCode);
        assertThat(dashboard.<List<String>>path("todayTrips.title")).containsExactly(todayTrip);
        assertThat(dashboard.<List<String>>path("futureTrips.title")).containsExactly(futureTrip);
        assertThat(dashboard.<List<String>>path("tickets.title")).containsExactly(ticket);
    }

    @Then("I see nothing of {string}")
    public void iSeeNothingOf(String companyName) {
        assertThat(otherCompanyNames).contains(companyName);
        String body = okDashboard().asString();
        for (String name : otherCompanyNames) {
            assertThat(body).as("data of " + companyName).doesNotContain(name);
        }
    }

    @Then("no company data is shown")
    public void noCompanyDataIsShown() {
        Response response = common.response();
        String body = response.asString();
        if (body.isBlank()) {
            return; // e.g. a 401 with no body: nothing shown at all
        }
        for (String section : SECTIONS) {
            assertThat(response.<Object>path(section)).as(section).isNull();
        }
        for (String name : otherCompanyNames) {
            assertThat(body).doesNotContain(name);
        }
    }

    @Then("the vehicle counts are:")
    public void theVehicleCountsAre(List<Map<String, String>> rows) {
        Response dashboard = okDashboard();
        for (Map<String, String> row : rows) {
            String state = vehicleState(row.get("state")).name();
            assertThat(dashboard.<Integer>path("vehicleCounts." + state)).as(state)
                .isEqualTo(Integer.parseInt(row.get("count")));
        }
    }

    @Then("every vehicle count is 0")
    public void everyVehicleCountIs0() {
        Response dashboard = okDashboard();
        for (VehicleState state : VehicleState.values()) {
            assertThat(dashboard.<Integer>path("vehicleCounts." + state.name())).as(state.name()).isZero();
        }
    }

    @Then("the vehicle list is:")
    public void theVehicleListIs(List<Map<String, String>> rows) {
        Response dashboard = okDashboard();
        assertThat(dashboard.<List<String>>path("vehicles.code"))
            .containsExactlyElementsOf(rows.stream().map(row -> row.get("code")).toList());
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            String vehicle = "vehicles[" + i + "].";
            assertThat(dashboard.<String>path(vehicle + "type")).isEqualTo(row.get("type"));
            assertThat(dashboard.<String>path(vehicle + "state")).isEqualTo(vehicleState(row.get("state")).name());
            assertThat(dashboard.<String>path(vehicle + "hubName")).isEqualTo(row.get("hub"));
            assertThat(new BigDecimal(dashboard.path(vehicle + "energyLevel").toString()))
                .isEqualByComparingTo(row.get("energy"));
            assertThat(dashboard.<String>path(vehicle + "lastTelemetryAt"))
                .isEqualTo(blankToNull(row.get("last telemetry")));
        }
    }

    @Then("the vehicle list shows {string}")
    public void theVehicleListShows(String code) {
        assertThat(okDashboard().<List<String>>path("vehicles.code")).contains(code);
    }

    @Then("the vehicle list does not show {string}")
    public void theVehicleListDoesNotShow(String code) {
        assertThat(okDashboard().<List<String>>path("vehicles.code")).doesNotContain(code);
    }

    @Then("the vehicle list shows only {string} and {string}")
    public void theVehicleListShowsOnly(String first, String second) {
        assertThat(okDashboard().<List<String>>path("vehicles.code")).containsExactly(first, second);
    }

    @Then("today's trips are, in order:")
    public void todaysTripsAre(List<Map<String, String>> rows) {
        assertTrips("todayTrips", rows);
    }

    @Then("the future trips are, in order:")
    public void theFutureTripsAre(List<Map<String, String>> rows) {
        assertTrips("futureTrips", rows);
    }

    @Then("today's trips are only {string}")
    public void todaysTripsAreOnly(String title) {
        assertThat(okDashboard().<List<String>>path("todayTrips.title")).containsExactly(title);
    }

    @Then("the future trips are only {string}")
    public void theFutureTripsAreOnly(String title) {
        assertThat(okDashboard().<List<String>>path("futureTrips.title")).containsExactly(title);
    }

    @Then("the trip {string} is flagged as missing {missing}")
    public void theTripIsFlaggedAsMissing(String title, List<Boolean> missing) {
        Map<String, Object> trip = tripTitled(title);
        assertThat(trip.get("missingVehicle")).as("missing vehicle").isEqualTo(missing.get(0));
        assertThat(trip.get("missingDriver")).as("missing driver").isEqualTo(missing.get(1));
    }

    @Then("the maintenance tickets are, in order:")
    public void theMaintenanceTicketsAre(List<Map<String, String>> rows) {
        Response dashboard = okDashboard();
        assertThat(dashboard.<List<String>>path("tickets.title"))
            .containsExactlyElementsOf(rows.stream().map(row -> row.get("title")).toList());
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            String ticket = "tickets[" + i + "].";
            assertThat(dashboard.<String>path(ticket + "vehicleCode")).isEqualTo(row.get("vehicle"));
            assertThat(dashboard.<String>path(ticket + "state")).isEqualTo(row.get("state"));
            assertThat(dashboard.<Boolean>path(ticket + "assigned"))
                .isEqualTo("Assigned".equals(row.get("technician")));
            assertThat(dashboard.<String>path(ticket + "slaDeadline")).isEqualTo(row.get("SLA deadline"));
        }
    }

    @Then("the maintenance tickets are only {string}")
    public void theMaintenanceTicketsAreOnly(String title) {
        assertThat(okDashboard().<List<String>>path("tickets.title")).containsExactly(title);
    }

    @Then("the ticket {string} is highlighted as overdue")
    public void theTicketIsHighlightedAsOverdue(String title) {
        assertThat(ticketTitled(title).get("overdue")).isEqualTo(true);
    }

    @Then("the ticket {string} is not highlighted as overdue")
    public void theTicketIsNotHighlightedAsOverdue(String title) {
        assertThat(ticketTitled(title).get("overdue")).isEqualTo(false);
    }

    @Then("the dashboard I opened still shows {string} as {state}")
    public void theDashboardIOpenedStillShows(String code, VehicleState state) {
        assertThat(stateIn(openedDashboard, code)).isEqualTo(state.name());
    }

    @Then("when I open the operator dashboard again it shows {string} as {state}")
    public void whenIOpenTheOperatorDashboardAgain(String code, VehicleState state) {
        Response refreshed = given().when().get(DASHBOARD);
        assertThat(refreshed.statusCode()).isEqualTo(200);
        assertThat(stateIn(refreshed, code)).isEqualTo(state.name());
    }

    @Then("the vehicles, today's trips, future trips and maintenance tickets sections are empty")
    public void theSectionsAreEmpty() {
        Response dashboard = okDashboard();
        for (String section : List.of("vehicles", "todayTrips", "futureTrips", "tickets")) {
            assertThat(dashboard.<List<Object>>path(section)).as(section).isEmpty();
        }
    }

    // ----- helpers -----

    /** The story says MAINTENANCE; the API and the database call it UNDER_MAINTENANCE (as in SCRUM-66). */
    private static VehicleState vehicleState(String name) {
        return "MAINTENANCE".equals(name) ? VehicleState.UNDER_MAINTENANCE : VehicleState.valueOf(name);
    }

    private static Instant instantOrNull(String text) {
        return text == null || text.isBlank() ? null : Instant.parse(text);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    private Response okDashboard() {
        Response response = common.response();
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response;
    }

    private void assertTrips(String section, List<Map<String, String>> rows) {
        Response dashboard = okDashboard();
        assertThat(dashboard.<List<String>>path(section + ".title"))
            .containsExactlyElementsOf(rows.stream().map(row -> row.get("title")).toList());
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            String trip = section + "[" + i + "].";
            assertThat(dashboard.<String>path(trip + "scheduledStart")).isEqualTo(row.get("start"));
            assertThat(dashboard.<String>path(trip + "scheduledEnd")).isEqualTo(row.get("end"));
            assertThat(dashboard.<String>path(trip + "state")).isEqualTo(row.get("state"));
            assertThat(dashboard.<Integer>path(trip + "bookedSeats") + "/" + dashboard.<Integer>path(trip + "capacity"))
                .isEqualTo(row.get("seats"));
            assertThat(dashboard.<String>path(trip + "vehicleCode")).isEqualTo(blankToNull(row.get("vehicle")));
            assertThat(dashboard.<String>path(trip + "driverName")).isEqualTo(blankToNull(row.get("driver")));
        }
    }

    /** The trip with this title, among today's and the future ones. */
    private Map<String, Object> tripTitled(String title) {
        Response dashboard = okDashboard();
        List<Map<String, Object>> all = new ArrayList<>(dashboard.<List<Map<String, Object>>>path("todayTrips"));
        all.addAll(dashboard.<List<Map<String, Object>>>path("futureTrips"));
        return all.stream().filter(trip -> title.equals(trip.get("title"))).findFirst()
            .orElseThrow(() -> new AssertionError("No trip " + title + " on the dashboard"));
    }

    private Map<String, Object> ticketTitled(String title) {
        return okDashboard().<List<Map<String, Object>>>path("tickets").stream()
            .filter(ticket -> title.equals(ticket.get("title"))).findFirst()
            .orElseThrow(() -> new AssertionError("No ticket " + title + " on the dashboard"));
    }

    private static String stateIn(Response dashboard, String code) {
        return dashboard.path("vehicles.find { it.code == '" + code + "' }.state");
    }

    private Hub hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        Hub saved = hubs.save(hub);
        hubsByName.put(name, saved);
        return saved;
    }

    private Vehicle vehicle(Company company, Hub hub, String code, VehicleCategory type, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(type).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicle;
    }

    private Vehicle vehicleOrNull(String code) {
        return code == null || code.isBlank() ? null : vehiclesByCode.get(code);
    }

    /** The driver with this first and last name, registered the first time a trip names them. */
    private Driver driverOrNull(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return null;
        }
        return driversByName.computeIfAbsent(fullName, name -> {
            String[] names = name.split(" ", 2);
            Driver driver = TestData.driverWithUniqueLicence(common.loggedInCompany());
            driver.setFname(names[0]);
            driver.setLname(names[1]);
            driver.setLicenceCategories(EnumSet.of(LicenceCategory.D));
            return drivers.save(driver);
        });
    }

    private Trip trip(Company company, Hub hub, String title, Instant start, Instant end, TripState state,
            Vehicle vehicle, Driver driver) {
        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setTitle(title);
        trip.setRoute(TRIP_ROUTE);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        trip.setDriver(driver);
        trip.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trips.save(trip);
    }

    /** A booking with no tourist: the dashboard only counts its seats. */
    private void booking(Trip trip, int seats, String state) {
        jdbc.update("""
                insert into booking (id, seats, price, status_id, trip_id, created_at, expires_at)
                values (?, ?, 15.00, (select id from booking_status where status = ?), ?, ?, ?)
                """, UUID.randomUUID(), seats, state, trip.getId(),
                Timestamp.from(Instant.parse("2026-11-28T10:00:00Z")),
                Timestamp.from(Instant.parse("2026-11-28T10:15:00Z")));
    }

    private void ticket(Vehicle vehicle, String title, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle(title);
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(deadline.minus(4, ChronoUnit.HOURS));
        ticket.setSlaDeadline(deadline);
        ticket.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        tickets.save(ticket);
    }
}
