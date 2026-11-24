package ua.tqs.joyride.integration.api.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * Synthetic data of the booking and itinerary API tests: tourists with their access token, and bookable trips. Tests
 * that commit their data (instead of rolling it back) call {@link #deleteCreated()} afterwards.
 */
@TestComponent
class BookingFixtures {

    static final BigDecimal PRICE = new BigDecimal("15.00");

    private final UserRepository users;
    private final TouristRepository tourists;
    private final CompanyRepository companies;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final VehicleTypeRepository vehicleTypes;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final JdbcTemplate jdbc;

    private final List<UUID> userIds = new ArrayList<>();
    private final List<Trip> createdTrips = new ArrayList<>();
    private final List<UUID> driverIds = new ArrayList<>();

    @SuppressWarnings("java:S107") // one repository per table the tests fill
    BookingFixtures(UserRepository users, TouristRepository tourists, CompanyRepository companies, HubRepository hubs,
            VehicleRepository vehicles, DriverRepository drivers, VehicleTypeRepository vehicleTypes,
            TripRepository trips, TripStatusRepository tripStatuses, JdbcTemplate jdbc) {
        this.users = users;
        this.tourists = tourists;
        this.companies = companies;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.vehicleTypes = vehicleTypes;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.jdbc = jdbc;
    }

    /** A tourist with a JoyRide account, and the access token Keycloak would issue them. */
    Jwt tourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        tourists.save(tourist);
        userIds.add(user.getId());
        return KeycloakTokens.accessToken(user.getExternalId(), user.getExternalId() + "@example.test",
                KeycloakTokens.ADULT_BIRTH_DATE, "TOURIST");
    }

    /**
     * A scheduled one-hour trip at {@link #PRICE} per seat, with its own company, hub, vehicle of this type and
     * driver: offered to tourists (SCRUM-54 AC9).
     */
    Trip trip(VehicleCategory vehicleType, Instant start, int capacity) {
        return trip("Test Trip", vehicleType, start, capacity);
    }

    /** The same, with this title (e.g. to find it in a message). */
    Trip trip(String title, VehicleCategory vehicleType, Instant start, int capacity) {
        Company company = companies.save(TestData.company());
        Hub hub = hubs.save(TestData.hub(company, null));
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setType(vehicleTypes.findByType(vehicleType).orElseThrow());
        vehicles.save(vehicle);

        Trip trip = TestData.trip(company, hub, vehicle);
        Driver driver = drivers.save(TestData.driverWithUniqueLicence(company));
        driverIds.add(driver.getId());
        trip.setDriver(driver);
        trip.setTitle(title);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(start.plusSeconds(3600));
        trip.setCapacity(capacity);
        trip.setPrice(PRICE);
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        Trip saved = trips.save(trip);
        createdTrips.add(saved);
        return saved;
    }

    /** Takes the driver off the trip: it is then no longer offered to tourists (SCRUM-54 AC9). */
    void removeDriver(Trip trip) {
        trip.setDriver(null);
        trips.save(trip);
    }

    /**
     * Deletes what this fixture created, the bookings of its trips and the itineraries of its tourists (with their
     * links to trips), children before parents.
     */
    void deleteCreated() {
        for (Trip trip : createdTrips) {
            jdbc.update("delete from booking where trip_id = ?", trip.getId());
        }
        for (UUID userId : userIds) {
            jdbc.update("delete from itinerary where user_id = ?", userId);
        }
        for (Trip trip : createdTrips) {
            trips.deleteById(trip.getId());
        }
        drivers.deleteAllById(driverIds);
        for (Trip trip : createdTrips) {
            vehicles.deleteById(trip.getVehicle().getId());
            hubs.deleteById(trip.getHub().getId());
            companies.deleteById(trip.getCompany().getId());
        }
        tourists.deleteAllById(userIds);
        users.deleteAllById(userIds);
        createdTrips.clear();
        driverIds.clear();
        userIds.clear();
    }
}
