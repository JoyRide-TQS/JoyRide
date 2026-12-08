package ua.tqs.joyride.unit.support;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.entity.tourist.Tourist;

/**
 * Entities for the unit tests. It only builds data: each test keeps its own stubs, and sets itself the values its
 * assertions depend on.
 */
public final class TestEntities {

    /** A route with two stops, in the JSON format of the trip's route column. */
    public static final String ROUTE_JSON = "{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, "
            + "\"lon\": -8.6536}, {\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}";

    private TestEntities() {
    }

    /** Gives the entity a random id, as the database would. */
    public static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    /** Like {@link #withId}, but keeps the id the entity already has: for stubs of a repository's save. */
    public static <T> T withIdIfMissing(T entity) {
        return ReflectionTestUtils.getField(entity, "id") == null ? withId(entity) : entity;
    }

    public static Company company() {
        return company("Synthetic Company");
    }

    public static Company company(String name) {
        Company company = withId(new Company());
        company.setName(name);
        return company;
    }

    public static Company company(String name, boolean active) {
        Company company = company(name);
        company.setActive(active);
        return company;
    }

    public static VehicleType vehicleType(VehicleCategory category) {
        VehicleType type = new VehicleType();
        type.setType(category);
        return type;
    }

    public static Hub hub(Company company, String name) {
        Hub hub = withId(new Hub());
        hub.setName(name);
        hub.setCompany(company);
        return hub;
    }

    /** A hub open from 08:00 to 22:00, so that the usual trips of a day fit in it (SCRUM-70 AC9). */
    public static Hub openHub(Company company, String name) {
        Hub hub = hub(company, name);
        hub.setOpeningHours(LocalTime.of(8, 0));
        hub.setClosingHours(LocalTime.of(22, 0));
        return hub;
    }

    /** A trip titled "Ria at sunset". Its capacity, price and route are left to the test. */
    public static Trip trip(Company company, Hub hub, TripState state, Instant start, Instant end) {
        Trip trip = withId(new Trip());
        trip.setTitle("Ria at sunset");
        trip.setCompany(company);
        trip.setHub(hub);
        trip.setStatus(tripStatus(state));
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        return trip;
    }

    public static Booking booking(Trip trip, BookingState state, int seats, String price) {
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setStatus(bookingStatus(state));
        booking.setSeats(seats);
        booking.setPrice(new BigDecimal(price));
        return booking;
    }

    public static Tourist touristWithAccount() {
        Tourist tourist = new Tourist();
        tourist.setUser(withId(new User()));
        return tourist;
    }

    public static TripStatus tripStatus(TripState state) {
        TripStatus status = new TripStatus();
        status.setStatus(state);
        return status;
    }

    /** A vehicle with an id, a code and a state, of no company. */
    public static Vehicle vehicle(String code, VehicleState state) {
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setCode(code);
        vehicle.setStatus(vehicleStatus(state));
        return vehicle;
    }

    public static VehicleStatus vehicleStatus(VehicleState state) {
        VehicleStatus status = new VehicleStatus();
        status.setStatus(state);
        return status;
    }

    public static BookingStatus bookingStatus(BookingState state) {
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        return status;
    }
}
