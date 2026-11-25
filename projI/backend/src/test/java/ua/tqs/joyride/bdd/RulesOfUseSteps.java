package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HeaderConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of rules_of_use.feature (SCRUM-70). The hubs and vehicle registration steps come from {@link HubSteps} and
 * {@link VehicleRegistrationSteps}. Everything else drives the REST API, like the web UI:
 * <ul>
 *   <li>{@code GET} and {@code PUT /api/v1/company/rules}: {@code minTripMinutes}, {@code maxTripMinutes},
 *   {@code bookingCutoffMinutes}, {@code paymentHoldMinutes}, {@code minEnergyLevel} (a percentage) and
 *   {@code turnaroundGapMinutes}, always of the logged-in operator's company; the defaults until it saves its
 *   own;</li>
 *   <li>the hub's {@code PUT} answers {@code scheduledTripsOutsideHours} (AC13).</li>
 * </ul>
 * The rules a company saved are deleted after each scenario, before {@link CommonSteps#tearDown()} deletes the
 * companies.
 */
public class RulesOfUseSteps {

    private static final String RULES = "/api/v1/company/rules";
    private static final String COMPANY_TRIPS = "/api/v1/company/trips";
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String TOURIST_TRIPS = "/api/v1/trips";
    private static final String HUBS = "/api/v1/hubs";
    private static final String VEHICLES = "/api/v1/vehicles";
    private static final String ROUTE = "{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, "
            + "\"lon\": -8.6536}, {\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}";

    /** The rules' fields as the feature names them. */
    private static final Map<String, String> FIELDS = Map.of(
            "minimum trip duration", "minTripMinutes",
            "maximum trip duration", "maxTripMinutes",
            "booking cutoff", "bookingCutoffMinutes",
            "payment hold time", "paymentHoldMinutes",
            "minimum energy level", "minEnergyLevel",
            "turnaround gap", "turnaroundGapMinutes");

    private final CommonSteps common;
    private final HubSteps hubSteps;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final VehicleTypeRepository vehicleTypes;
    private final DriverRepository drivers;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;

    private final Map<String, Trip> tripsByTitle = new HashMap<>();
    private UUID existingBookingId;
    private int vehicleCount;

    @SuppressWarnings("java:S107") // one repository per table the scenarios set up
    public RulesOfUseSteps(CommonSteps common, HubSteps hubSteps, MutableClock clock, JdbcTemplate jdbc,
            HubRepository hubs, VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses,
            VehicleTypeRepository vehicleTypes, DriverRepository drivers, TripRepository trips,
            TripStatusRepository tripStatuses) {
        this.common = common;
        this.hubSteps = hubSteps;
        this.clock = clock;
        this.jdbc = jdbc;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.vehicleTypes = vehicleTypes;
        this.drivers = drivers;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
    }

    /** The companies' rules point to the companies: deleted before CommonSteps deletes them. */
    @After(order = 20000)
    public void deleteRules() {
        jdbc.update("delete from company_rules");
    }

    @ParameterType("booking cutoff|payment hold time|turnaround gap|minimum energy level")
    public String ruleName(String name) {
        return name;
    }

    @ParameterType("created|refused because its duration is outside the range|refused because it is outside the "
            + "opening hours")
    public String scheduleResult(String result) {
        return result;
    }

    // ----- Given -----

    /** AC1: registering a company (SCRUM-48) saves no rules: it has the defaults. */
    @Given("the company {string} was just registered with its first operator")
    public void theCompanyWasJustRegistered(String name) {
        common.company(name);
    }

    @Given("my company's booking cutoff is {int} min, payment hold time {int} min, minimum energy level {int}% and "
            + "turnaround gap {int} min")
    public void myCompanysRulesAre(int cutoff, int hold, int energy, int gap) {
        assertThat(putRules(rules(30, 480, cutoff, hold, energy, gap)).statusCode()).isEqualTo(200);
    }

    @Given("the rules of use of {string} have a booking cutoff of {int} min")
    public void theRulesOfUseOfHaveABookingCutoff(String company, int cutoff) {
        jdbc.update("""
                insert into company_rules (company_id, min_trip_minutes, max_trip_minutes, booking_cutoff_minutes,
                    payment_hold_minutes, min_energy_level, turnaround_gap_minutes)
                values (?, 30, 480, ?, 15, 30, 15)
                """, common.company(company).getId(), cutoff);
    }

    @Given("my company has the bookable trip {string} tomorrow at {int}:{int} from {string} at {bigdecimal} per seat")
    public void myCompanyHasTheBookableTrip(String title, int hour, int minute, String hubName, BigDecimal price) {
        Hub hub = hubs.findById(hubSteps.hubId(hubName)).orElseThrow();
        Instant start = lisbon(tomorrow(), hour, minute);
        Trip trip = trip(hub, title, start, start.plus(Duration.ofHours(1)), vehicle(hub, EnergyType.ELECTRIC, "80"),
                driver(hub));
        trip.setPrice(price);
        tripsByTitle.put(title, trips.save(trip));
    }

    @Given("a tourist has a confirmed booking of {int} seat(s) on the trip {string} at {bigdecimal}")
    public void aTouristHasAConfirmedBooking(int seats, String title, BigDecimal price) {
        existingBookingId = UUID.randomUUID();
        Instant madeAt = clock.instant().minus(Duration.ofDays(1));
        jdbc.update("""
                insert into booking (id, seats, price, status_id, trip_id, code, created_at, expires_at)
                values (?, ?, ?, (select id from booking_status where status = 'CONFIRMED'), ?, 'RULES-01', ?, ?)
                """, existingBookingId, seats, price.multiply(BigDecimal.valueOf(seats)),
                tripsByTitle.get(title).getId(), Timestamp.from(madeAt), Timestamp.from(madeAt.plusSeconds(900)));
    }

    // ----- When -----

    @When("I open the rules of use")
    public void iOpenTheRulesOfUse() {
        common.setResponse(given().when().get(RULES));
    }

    @When("I set the minimum trip duration to {int} min and the maximum to {int} h")
    public void iSetTheTripDurations(int minimum, int maximumHours) {
        Map<String, Object> rules = currentRules();
        rules.put("minTripMinutes", minimum);
        rules.put("maxTripMinutes", maximumHours * 60);
        common.setResponse(putRules(rules));
    }

    @When("I set the booking cutoff to {int} min, the payment hold time to {int} min, the minimum energy level to "
            + "{int}% and the turnaround gap to {int} min")
    public void iSetTheBookingRules(int cutoff, int hold, int energy, int gap) {
        Map<String, Object> rules = currentRules();
        rules.put("bookingCutoffMinutes", cutoff);
        rules.put("paymentHoldMinutes", hold);
        rules.put("minEnergyLevel", energy);
        rules.put("turnaroundGapMinutes", gap);
        common.setResponse(putRules(rules));
    }

    @When("I set the {ruleName} to {word}")
    public void iSetTheRuleTo(String rule, String value) {
        Map<String, Object> rules = currentRules();
        rules.put(FIELDS.get(rule), new BigDecimal(value));
        common.setResponse(putRules(rules));
    }

    @When("I create a trip from the hub {string} on {string} from {string} to {string}")
    public void iCreateATrip(String hubName, String day, String from, String to) {
        LocalDate date = LocalDate.parse(day);
        Map<String, Object> body = tripBody("Ria by boat", hubSteps.hubId(hubName),
                lisbon(date, LocalTime.parse(from)), lisbon(date, LocalTime.parse(to)), new BigDecimal("15.00"));
        common.setResponse(given().contentType(ContentType.JSON).body(body).when().post(COMPANY_TRIPS));
    }

    @When("I set the price of the trip {string} to {bigdecimal}")
    public void iSetThePriceOfTheTrip(String title, BigDecimal price) {
        Trip trip = trips.findById(tripsByTitle.get(title).getId()).orElseThrow();
        Map<String, Object> body = tripBody(trip.getTitle(), trip.getHub().getId(), trip.getScheduledStart(),
                trip.getScheduledEnd(), price);
        body.put("capacity", trip.getCapacity());
        common.setResponse(given().contentType(ContentType.JSON).body(body)
                .when().put(COMPANY_TRIPS + "/" + trip.getId()));
    }

    // ----- Then -----

    @Then("I see the rules of use:")
    public void iSeeTheRulesOfUse(Map<String, String> expected) {
        Response response = ok(common.response());
        for (Map.Entry<String, String> rule : expected.entrySet()) {
            assertThat(new BigDecimal(response.path(FIELDS.get(rule.getKey())).toString()))
                    .as(rule.getKey()).isEqualByComparingTo(asNumber(rule.getValue()));
        }
    }

    @Then("my company's rules have a minimum trip duration of {int} min and a maximum of {int} h")
    public void myCompanysTripDurationsAre(int minimum, int maximumHours) {
        Response rules = ok(given().when().get(RULES));
        assertThat(rules.<Integer>path("minTripMinutes")).isEqualTo(minimum);
        assertThat(rules.<Integer>path("maxTripMinutes")).isEqualTo(maximumHours * 60);
    }

    @Then("my company's rules have a booking cutoff of {int} min, a payment hold time of {int} min, a minimum energy "
            + "level of {int}% and a turnaround gap of {int} min")
    public void myCompanysBookingRulesAre(int cutoff, int hold, int energy, int gap) {
        Response rules = ok(given().when().get(RULES));
        assertThat(rules.<Integer>path("bookingCutoffMinutes")).isEqualTo(cutoff);
        assertThat(rules.<Integer>path("paymentHoldMinutes")).isEqualTo(hold);
        assertThat(new BigDecimal(rules.path("minEnergyLevel").toString())).isEqualByComparingTo(String.valueOf(energy));
        assertThat(rules.<Integer>path("turnaroundGapMinutes")).isEqualTo(gap);
    }

    @Then("the rules are refused with a validation error")
    public void theRulesAreRefusedWithAValidationError() {
        Response response = common.response();
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.<Map<String, String>>path("errors")).isNotEmpty();
    }

    @Then("the hub {string} shows {int}\\/{int} vehicles")
    public void theHubShowsVehicles(String name, int stored, int maximum) {
        UUID hubId = hubSteps.hubId(name);
        assertThat(ok(given().when().get(HUBS + "/" + hubId)).<Integer>path("maxVehicles")).isEqualTo(maximum);
        List<String> hubIds = ok(given().when().get(VEHICLES)).path("hubId");
        assertThat(hubIds.stream().filter(hubId.toString()::equals)).hasSize(stored);
    }

    @Then("the trip is {scheduleResult}")
    public void theTripIs(String result) {
        Response response = common.response();
        if ("created".equals(result)) {
            assertThat(response.statusCode()).as(response.asString()).isEqualTo(201);
            return;
        }
        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(response.<String>path("detail"))
                .contains(result.contains("duration") ? "duration" : "opening hours");
    }

    @Then("tourists see the trip {string} at {bigdecimal} when they search and book")
    public void touristsSeeTheTripAt(String title, BigDecimal price) {
        assertThat(common.response().statusCode()).isEqualTo(200);
        Response found = asAnotherTourist().queryParam("date", tomorrow().toString()).when().get(TOURIST_TRIPS);
        List<Map<String, Object>> results = ok(found).path("findAll { it.title == '" + title + "' }");
        assertThat(results).singleElement()
                .satisfies(trip -> assertThat(new BigDecimal(trip.get("price").toString())).isEqualByComparingTo(price));
        Response booked = book(tripsByTitle.get(title), 1);
        assertThat(new BigDecimal(booked.path("price").toString())).isEqualByComparingTo(price);
    }

    @Then("the trip {string} still costs {bigdecimal}")
    public void theTripStillCosts(String title, BigDecimal price) {
        assertThat(trips.findById(tripsByTitle.get(title).getId()).orElseThrow().getPrice())
                .isEqualByComparingTo(price);
    }

    @Then("the existing booking keeps its price of {bigdecimal}")
    public void theExistingBookingKeepsItsPrice(BigDecimal price) {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select price from booking where id = ?", BigDecimal.class, existingBookingId))
                .isEqualByComparingTo(price);
    }

    @Then("a new booking of {int} seat(s) on the trip {string} is charged {bigdecimal}")
    public void aNewBookingIsCharged(int seats, String title, BigDecimal price) {
        assertThat(new BigDecimal(book(tripsByTitle.get(title), seats).path("price").toString()))
                .isEqualByComparingTo(price);
    }

    @Then("a tourist cannot book a trip of my company that leaves in {int} minutes")
    public void aTouristCannotBookATripLeavingIn(int minutes) { // BR12
        Hub hub = myHub();
        Instant start = clock.instant().plus(Duration.ofMinutes(minutes));
        Trip trip = trips.save(trip(hub, "Leaving soon", start, start.plus(Duration.ofHours(1)),
                vehicle(hub, EnergyType.ELECTRIC, "80"), driver(hub)));

        assertThat(bookingRequest(trip, 1).statusCode()).isEqualTo(422);
    }

    @Then("a tourist's new booking on a trip of my company has {int} minutes to pay")
    public void aTouristsNewBookingHasMinutesToPay(int minutes) { // BR15
        Hub hub = myHub();
        Instant start = lisbon(tomorrow(), 10, 0);
        Trip trip = trips.save(trip(hub, "Tomorrow morning", start, start.plus(Duration.ofHours(1)),
                vehicle(hub, EnergyType.ELECTRIC, "80"), driver(hub)));

        Response booked = book(trip, 1);
        assertThat(Instant.parse(booked.path("expiresAt")))
                .isEqualTo(clock.instant().plus(Duration.ofMinutes(minutes)));
    }

    @Then("an electric vehicle with {int}% energy cannot be assigned to a trip of my company")
    public void anElectricVehicleCannotBeAssigned(int energy) { // BR7
        Hub hub = myHub();
        Instant start = lisbon(tomorrow(), 14, 0);
        Trip trip = trips.save(trip(hub, "Afternoon", start, start.plus(Duration.ofHours(1)), null, null));
        Vehicle low = vehicle(hub, EnergyType.ELECTRIC, String.valueOf(energy));

        Response response = assign(trip, low);
        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(response.<String>path("detail")).contains("energy level is too low");
    }

    @Then("a vehicle cannot be assigned to a trip that starts {int} minutes after its previous trip ends")
    public void aVehicleCannotBeAssignedWithinTheGap(int minutes) { // BR8
        Hub hub = myHub();
        Vehicle boat = vehicle(hub, EnergyType.ELECTRIC, "80");
        Instant firstStart = lisbon(tomorrow(), 15, 0);
        Instant firstEnd = firstStart.plus(Duration.ofHours(1));
        trips.save(trip(hub, "First", firstStart, firstEnd, boat, null));
        Instant nextStart = firstEnd.plus(Duration.ofMinutes(minutes));
        Trip next = trips.save(trip(hub, "Next", nextStart, nextStart.plus(Duration.ofHours(1)), null, null));

        Response response = assign(next, boat);
        assertThat(response.statusCode()).isEqualTo(422);
    }

    @Then("I am warned that the scheduled trip {string} is outside the new hours")
    public void iAmWarnedThatTheTripIsOutsideTheNewHours(String title) { // AC13
        Response response = ok(common.response());
        assertThat(response.<List<String>>path("scheduledTripsOutsideHours.title")).containsExactly(title);
    }

    @Then("the trip {string} stays SCHEDULED with its booking unchanged")
    public void theTripStaysScheduledWithItsBooking(String title) {
        Trip trip = trips.findById(tripsByTitle.get(title).getId()).orElseThrow();
        assertThat(tripStatuses.findById(trip.getStatus().getId()).orElseThrow().getStatus())
                .isEqualTo(TripState.SCHEDULED);
        assertThat(jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, existingBookingId)).isEqualTo("CONFIRMED");
    }

    @Then("the rules of use of {string} still have a booking cutoff of {int} min")
    public void theRulesOfUseOfStillHaveABookingCutoff(String company, int cutoff) {
        assertThat(common.response().statusCode()).isEqualTo(200); // saved, but for the operator's own company
        Company other = common.company(company);
        assertThat(jdbc.queryForObject("select booking_cutoff_minutes from company_rules where company_id = ?",
                Integer.class, other.getId())).isEqualTo(cutoff);
    }

    // ----- helpers -----

    private static Map<String, Object> rules(int minTrip, int maxTrip, int cutoff, int hold, int energy, int gap) {
        Map<String, Object> rules = new HashMap<>();
        rules.put("minTripMinutes", minTrip);
        rules.put("maxTripMinutes", maxTrip);
        rules.put("bookingCutoffMinutes", cutoff);
        rules.put("paymentHoldMinutes", hold);
        rules.put("minEnergyLevel", energy);
        rules.put("turnaroundGapMinutes", gap);
        return rules;
    }

    /** The rules the company has now, to change one of them. */
    private Map<String, Object> currentRules() {
        return new HashMap<>(ok(given().when().get(RULES)).<Map<String, Object>>path(""));
    }

    private static Response putRules(Map<String, Object> rules) {
        return given().contentType(ContentType.JSON).body(rules).when().put(RULES);
    }

    private static Response ok(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response;
    }

    /** "30 min" is 30, "8 h" is 480 (minutes), "30%" is 30. */
    private static BigDecimal asNumber(String value) {
        String[] parts = value.replace("%", "").trim().split(" ");
        BigDecimal number = new BigDecimal(parts[0]);
        return parts.length > 1 && "h".equals(parts[1]) ? number.multiply(BigDecimal.valueOf(60)) : number;
    }

    private LocalDate tomorrow() {
        return LocalDate.ofInstant(clock.instant(), ClockConfig.PLATFORM_ZONE).plusDays(1);
    }

    private static Instant lisbon(LocalDate date, int hour, int minute) {
        return lisbon(date, LocalTime.of(hour, minute));
    }

    private static Instant lisbon(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(ClockConfig.PLATFORM_ZONE).toInstant();
    }

    private Hub myHub() {
        return hubs.findAll().stream()
                .filter(hub -> hub.getCompany().getId().equals(common.loggedInCompany().getId()))
                .findFirst().orElseThrow();
    }

    private static Map<String, Object> tripBody(String title, UUID hubId, Instant start, Instant end,
            BigDecimal price) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("hubId", hubId);
        body.put("route", List.of(
                Map.of("name", "Canal Central", "latitude", 40.6411, "longitude", -8.6536),
                Map.of("name", "Costa Nova", "latitude", 40.6119, "longitude", -8.7517)));
        body.put("scheduledStart", start.toString());
        body.put("scheduledEnd", end.toString());
        body.put("capacity", 10);
        body.put("pricePerSeat", price);
        return body;
    }

    /** A vehicle of 20 seats at the hub, available, with a B licence. */
    private Vehicle vehicle(Hub hub, EnergyType energyType, String energyLevel) {
        Vehicle vehicle = TestData.vehicle(hub.getCompany(), hub);
        vehicle.setCode("RULES-" + (++vehicleCount));
        vehicle.setEnergyType(energyType);
        vehicle.setEnergyLevel(new BigDecimal(energyLevel));
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        return vehicles.save(vehicle);
    }

    private Driver driver(Hub hub) {
        Driver driver = TestData.driverWithUniqueLicence(hub.getCompany());
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.B));
        return drivers.save(driver);
    }

    /** A scheduled trip of 10 seats at 15.00; a null vehicle or driver is not assigned. */
    private Trip trip(Hub hub, String title, Instant start, Instant end, Vehicle vehicle, Driver driver) {
        Trip trip = TestData.trip(hub.getCompany(), hub, vehicle);
        trip.setTitle(title);
        trip.setRoute(ROUTE);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        trip.setCapacity(10);
        trip.setDriver(driver);
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trip;
    }

    private Response assign(Trip trip, Vehicle vehicle) {
        return given().contentType(ContentType.JSON).body(Map.of("vehicleId", vehicle.getId()))
                .when().put(COMPANY_TRIPS + "/" + trip.getId() + "/assignment");
    }

    /** Books seats as a tourist other than the logged-in operator; the booking must be created. */
    private Response book(Trip trip, int seats) {
        Response booked = bookingRequest(trip, seats);
        assertThat(booked.statusCode()).as(booked.asString()).isEqualTo(201);
        return booked;
    }

    private Response bookingRequest(Trip trip, int seats) {
        return asAnotherTourist().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip.getId(), "seats", seats)).when().post(BOOKINGS);
    }

    private RequestSpecification asAnotherTourist() {
        return given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName(HttpHeaders.AUTHORIZATION)))
                .header(HttpHeaders.AUTHORIZATION, common.anotherTouristAuthorization());
    }
}
