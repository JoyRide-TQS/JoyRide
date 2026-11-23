package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.bdd.CommonSteps;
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
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of tourist/search_available_trips.feature (SCRUM-58). They drive the REST API, like the web UI will:
 * {@code GET /api/v1/trips} with the optional filters {@code date} (yyyy-MM-dd), {@code companyId} (UUID),
 * {@code vehicleType} (MOLICEIRO, TUKTUK, KART or TOURIST_TRAIN) and {@code departurePoint} (hub name, ignoring
 * case). It answers a JSON array of trips with {@code id}, {@code title}, {@code companyName},
 * {@code vehicleType}, {@code departurePoint}, {@code startTime}, {@code durationMinutes}, {@code price},
 * {@code seatsLeft} and {@code full}.
 * Saved data is deleted by {@link CommonSteps#tearDown()}.
 */
public class TripSearchSteps {

    private static final String TRIPS = "/api/v1/trips";

    /** Trip of the "Given a trip ..." steps, besides the Background ones: what is not said about it does not matter. */
    private static final String THIS_TRIP_TITLE = "This trip";
    private static final String THIS_TRIP_COMPANY = "Company A";
    private static final String THIS_TRIP_HUB = "Hub Ria";
    private static final Duration THIS_TRIP_STARTS_IN = Duration.ofHours(2);

    private final CommonSteps common;
    private final MutableClock clock;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final VehicleTypeRepository vehicleTypes;
    private final BookingRepository bookings;
    private final BookingStatusRepository bookingStatuses;

    /** Hubs by company and name: two companies may each have a hub with the same name. */
    private final Map<String, Hub> hubsByCompanyAndName = new HashMap<>();
    private Trip thisTrip;

    @SuppressWarnings("java:S107") // one repository per table the scenarios fill
    public TripSearchSteps(CommonSteps common, MutableClock clock, TripRepository trips,
            TripStatusRepository tripStatuses, HubRepository hubs, VehicleRepository vehicles, DriverRepository drivers,
            VehicleTypeRepository vehicleTypes, BookingRepository bookings, BookingStatusRepository bookingStatuses) {
        this.common = common;
        this.clock = clock;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.vehicleTypes = vehicleTypes;
        this.bookings = bookings;
        this.bookingStatuses = bookingStatuses;
    }

    @ParameterType("date|company|vehicle type|departure point")
    public String filter(String name) {
        return name;
    }

    /** "Old town ride, City train tour" */
    @ParameterType(".+")
    public List<String> titles(String list) {
        return Arrays.stream(list.split(",")).map(String::trim).toList();
    }

    @ParameterType("SCHEDULED|IN_PROGRESS|COMPLETED|CANCELLED")
    public TripState tripState(String name) {
        return TripState.valueOf(name);
    }

    /** "00:29:59": hours, minutes and seconds. */
    @ParameterType("\\d{2}:\\d{2}:\\d{2}")
    public Duration timeUntil(String time) {
        return Duration.ofSeconds(LocalTime.parse(time).toSecondOfDay());
    }

    // ----- Given -----

    @Given("there are scheduled trips:")
    public void thereAreScheduledTrips(List<Map<String, String>> rows) {
        for (Map<String, String> row : rows) {
            saveTrip(row.get("title"), row.get("company"), row.get("departure point"),
                    VehicleCategory.valueOf(row.get("vehicle type")), Instant.parse(row.get("start")),
                    Instant.parse(row.get("end")), new BigDecimal(row.get("price")),
                    Integer.parseInt(row.get("capacity")), Integer.parseInt(row.get("seats booked")),
                    TripState.SCHEDULED);
        }
    }

    @Given("a trip is {tripState}")
    public void aTripIs(TripState state) {
        Instant start = clock.instant().plus(THIS_TRIP_STARTS_IN);
        thisTrip = saveThisTrip(start, 10, 0, state);
        if (state == TripState.IN_PROGRESS || state == TripState.COMPLETED) {
            thisTrip.setActualStart(clock.instant());
            thisTrip = trips.save(thisTrip);
        }
    }

    @Given("a trip departs in {timeUntil}")
    public void aTripDepartsIn(Duration timeUntil) {
        thisTrip = saveThisTrip(clock.instant().plus(timeUntil), 10, 0, TripState.SCHEDULED);
    }

    @Given("a trip has 0 seats left")
    public void aTripHasNoSeatsLeft() {
        thisTrip = saveThisTrip(clock.instant().plus(THIS_TRIP_STARTS_IN), 4, 4, TripState.SCHEDULED);
    }

    // ----- When -----

    @When("I search trips by {filter} {string}")
    public void iSearchTripsBy(String filter, String value) {
        search(Map.of(filter, value));
    }

    @When("I search trips with:")
    public void iSearchTripsWith(Map<String, String> filters) {
        search(filters);
    }

    @When("I search trips without filters")
    public void iSearchTripsWithoutFilters() {
        search(Map.of());
    }

    /** No trip of the Background is a kart trip, so this filter is valid but matches nothing. */
    @When("no trip matches my filters")
    public void noTripMatchesMyFilters() {
        search(Map.of("vehicle type", VehicleCategory.KART.name()));
    }

    // ----- Then -----

    @Then("only these trips are listed: {titles}")
    public void onlyTheseTripsAreListed(List<String> titles) {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(common.response().jsonPath().getList("title", String.class))
                .containsExactlyInAnyOrderElementsOf(titles);
    }

    @Then("the trip {string} is listed with:")
    public void theTripIsListedWith(String title, Map<String, String> expected) {
        assertThat(common.response().statusCode()).isEqualTo(200);
        Map<String, Object> trip = listedTrip("title", title);

        assertThat(trip.get("companyName")).isEqualTo(expected.get("company"));
        assertThat(trip.get("vehicleType")).isEqualTo(expected.get("vehicle type"));
        assertThat(trip.get("departurePoint")).isEqualTo(expected.get("departure point"));
        assertThat(Instant.parse(String.valueOf(trip.get("startTime"))))
                .isEqualTo(Instant.parse(expected.get("start time")));
        assertThat(trip.get("durationMinutes"))
                .isEqualTo(Integer.parseInt(expected.get("duration").replace(" minutes", "")));
        assertThat(new BigDecimal(String.valueOf(trip.get("price"))))
                .isEqualByComparingTo(new BigDecimal(expected.get("price")));
        assertThat(trip.get("seatsLeft")).isEqualTo(Integer.parseInt(expected.get("seats left")));
    }

    @Then("I get an empty list with a \"no trips found\" message, not an error")
    public void iGetAnEmptyList() {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(common.response().jsonPath().getList("$")).isEmpty();
    }

    @Then("this trip is listed")
    public void thisTripIsListed() {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(listedIds()).contains(thisTrip.getId().toString());
    }

    @Then("this trip is not listed")
    public void thisTripIsNotListed() {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(listedIds()).doesNotContain(thisTrip.getId().toString());
    }

    @Then("this trip is listed as full")
    public void thisTripIsListedAsFull() {
        assertThat(common.response().statusCode()).isEqualTo(200);
        Map<String, Object> trip = listedTrip("id", thisTrip.getId().toString());
        assertThat(trip.get("seatsLeft")).isEqualTo(0);
        assertThat(trip.get("full")).isEqualTo(true);
    }

    @Then("it cannot be selected")
    public void itCannotBeSelected() {
        Map<String, Object> trip = listedTrip("id", thisTrip.getId().toString());
        assertThat(trip.get("full")).isEqualTo(true);
    }

    // ----- Helpers -----

    /**
     * A scheduled trip with this many seats left, for other features (e.g. booking). Two seats are already booked
     * and paid by another tourist, so the seats left are counted from bookings, not just the capacity.
     */
    public Trip scheduledTrip(VehicleCategory vehicleType, Instant start, BigDecimal price, int seatsLeft) {
        int seatsBookedByOthers = 2;
        return saveTrip(THIS_TRIP_TITLE, THIS_TRIP_COMPANY, THIS_TRIP_HUB, vehicleType, start,
                start.plus(Duration.ofHours(1)), price, seatsLeft + seatsBookedByOthers, seatsBookedByOthers,
                TripState.SCHEDULED);
    }

    /**
     * A scheduled trip with this title and company and this many seats left, for other features (e.g. itineraries).
     * Like {@link #scheduledTrip(VehicleCategory, Instant, BigDecimal, int)}, two seats are booked by others.
     */
    @SuppressWarnings("java:S107") // mirrors the columns of the itinerary feature's trips table
    public Trip scheduledTrip(String title, String companyName, VehicleCategory vehicleType, Instant start,
            Instant end, BigDecimal price, int seatsLeft) {
        int seatsBookedByOthers = 2;
        return saveTrip(title, companyName, THIS_TRIP_HUB, vehicleType, start, end, price,
                seatsLeft + seatsBookedByOthers, seatsBookedByOthers, TripState.SCHEDULED);
    }

    /** Other tourists book (and pay) these seats on the trip. */
    public void bookedByOthers(Trip trip, int seats) {
        saveBooking(trip, seats);
    }

    /**
     * Sends the search with the filters named as in the feature. Company names become the company's id; a name the
     * scenario never created is sent as it is, so malformed values (AC4) reach the API unchanged.
     */
    private void search(Map<String, String> filters) {
        RequestSpecification request = given();
        filters.forEach((filter, value) -> {
            switch (filter) {
                case "date" -> request.queryParam("date", value);
                case "company" -> request.queryParam("companyId", common.existingCompany(value)
                        .map(company -> company.getId().toString()).orElse(value));
                case "vehicle type" -> request.queryParam("vehicleType", value);
                case "departure point" -> request.queryParam("departurePoint", value);
                default -> throw new IllegalArgumentException("Unknown filter: " + filter);
            }
        });
        common.setResponse(request.when().get(TRIPS));
    }

    private Map<String, Object> listedTrip(String field, String value) {
        List<Map<String, Object>> listed = common.response().jsonPath().getList("$");
        return listed.stream()
                .filter(trip -> value.equals(String.valueOf(trip.get(field))))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No listed trip with " + field + " " + value));
    }

    private List<String> listedIds() {
        return common.response().jsonPath().getList("id", String.class);
    }

    private Trip saveThisTrip(Instant start, int capacity, int seatsBooked, TripState state) {
        return saveTrip(THIS_TRIP_TITLE, THIS_TRIP_COMPANY, THIS_TRIP_HUB, VehicleCategory.MOLICEIRO, start,
                start.plus(Duration.ofHours(1)), new BigDecimal("10.00"), capacity, seatsBooked, state);
    }

    @SuppressWarnings("java:S107") // mirrors the columns of the "there are scheduled trips" table
    private Trip saveTrip(String title, String companyName, String hubName, VehicleCategory vehicleType,
            Instant start, Instant end, BigDecimal price, int capacity, int seatsBooked, TripState state) {
        Company company = common.company(companyName);
        Hub hub = hub(company, hubName);
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setType(vehicleTypes.findByType(vehicleType).orElseThrow());
        vehicles.save(vehicle);

        Trip trip = TestData.trip(company, hub, vehicle);
        trip.setDriver(drivers.save(TestData.driverWithUniqueLicence(company)));
        trip.setTitle(title);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        trip.setPrice(price);
        trip.setCapacity(capacity);
        trip.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        Trip saved = trips.save(trip);

        if (seatsBooked > 0) {
            saveBooking(saved, seatsBooked);
        }
        return saved;
    }

    /** Seats booked by other tourists (who they are does not matter here), already paid. */
    private void saveBooking(Trip trip, int seats) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setSeats(seats);
        booking.setPrice(trip.getPrice().multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(bookingStatuses.findByStatus(BookingState.CONFIRMED).orElseThrow());
        booking.setCode("BK-" + trip.getId().toString().substring(0, 8));
        bookings.save(booking);
    }

    private Hub hub(Company company, String name) {
        return hubsByCompanyAndName.computeIfAbsent(company.getId() + "/" + name, key -> {
            Hub hub = TestData.hub(company, null);
            hub.setName(name);
            return hubs.save(hub);
        });
    }
}
