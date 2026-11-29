package ua.tqs.joyride.support;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;

/**
 * Shared synthetic data and authentication helper for API integration tests. Registers every issued token with
 * {@link IssuedTokens} so requests exercise the real Spring Security chain and {@code KeycloakCurrentUserProvider}.
 * Non-transactional tests that commit their data call {@link #deleteCreated()} in {@code @AfterEach}; transactional
 * tests roll back automatically and {@link ApiTestResetExtension} clears the tracking lists after each test.
 */
public class ApiFixtures {

    public static final BigDecimal PRICE = new BigDecimal("15.00");

    private final IssuedTokens tokens;
    private final UserRepository users;
    private final TouristRepository tourists;
    private final OperatorRepository operators;
    private final AdminRepository admins;
    private final CompanyRepository companies;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final VehicleTypeRepository vehicleTypes;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final JdbcTemplate jdbc;

    private final List<UUID> touristUserIds = new ArrayList<>();
    private final List<UUID> operatorUserIds = new ArrayList<>();
    private final List<UUID> adminUserIds = new ArrayList<>();
    private final List<Trip> createdTrips = new ArrayList<>();
    private final List<UUID> driverIds = new ArrayList<>();

    @SuppressWarnings("java:S107") // shared test fixture spanning the main aggregate repositories
    public ApiFixtures(IssuedTokens tokens, UserRepository users, TouristRepository tourists,
            OperatorRepository operators, AdminRepository admins, CompanyRepository companies, HubRepository hubs,
            VehicleRepository vehicles, DriverRepository drivers, VehicleTypeRepository vehicleTypes,
            TripRepository trips, TripStatusRepository tripStatuses, JdbcTemplate jdbc) {
        this.tokens = tokens;
        this.users = users;
        this.tourists = tourists;
        this.operators = operators;
        this.admins = admins;
        this.companies = companies;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.vehicleTypes = vehicleTypes;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.jdbc = jdbc;
    }

    /** A tourist with a JoyRide account and a registered Keycloak-shaped access token. */
    public Jwt tourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        tourists.save(tourist);
        touristUserIds.add(user.getId());
        return tokenFor(user.getExternalId(), "TOURIST");
    }

    /** An operator belonging to {@code company} (or without a company when {@code null}). */
    public Jwt operatorOf(Company company) {
        User user = users.save(TestData.user());
        Operator operator = new Operator();
        operator.setUser(user);
        operator.setCompany(company);
        operators.save(operator);
        operatorUserIds.add(user.getId());
        return tokenFor(user.getExternalId(), "OPERATOR");
    }

    /** An operator account with no company assigned yet. */
    public Jwt operatorWithoutCompany() {
        return operatorOf(null);
    }

    /** A platform admin with a JoyRide account and a registered access token. */
    public Jwt admin() {
        User user = users.save(TestData.user());
        Admin admin = new Admin();
        admin.setUser(user);
        admins.save(admin);
        adminUserIds.add(user.getId());
        return tokenFor(user.getExternalId(), "ADMIN");
    }

    /** Registers and returns a token for an existing {@link User} without creating a new profile. */
    public Jwt tokenFor(User user, String role) {
        return tokenFor(user.getExternalId(), role);
    }

    /** Registers and returns a Keycloak-shaped access token for {@code sub} with the given realm role. */
    public Jwt tokenFor(String sub, String role) {
        return tokenFor(sub, role, KeycloakTokens.ADULT_BIRTH_DATE);
    }

    /** Registers and returns a Keycloak-shaped access token with an explicit birth date (e.g. BR1 age check). */
    public Jwt tokenFor(String sub, String role, LocalDate birthDate) {
        return tokens.register(KeycloakTokens.accessToken(sub, sub + "@example.test", birthDate, role));
    }

    /** Attaches the bearer header for {@code token} (registering it if needed). */
    public MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        tokens.register(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }

    /**
     * A scheduled one-hour trip at {@link #PRICE} per seat, with its own company, hub, vehicle of this type and
     * driver: offered to tourists (SCRUM-54 AC9).
     */
    public Trip trip(VehicleCategory vehicleType, Instant start, int capacity) {
        return trip("Test Trip", vehicleType, start, capacity);
    }

    /** The same, with this title (e.g. to find it in a message). */
    public Trip trip(String title, VehicleCategory vehicleType, Instant start, int capacity) {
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
    public void removeDriver(Trip trip) {
        trip.setDriver(null);
        trips.save(trip);
    }

    /**
     * Deletes what this fixture created, the bookings of its trips and the itineraries of its tourists (children
     * before parents). For non-transactional tests that commit their data.
     */
    public void deleteCreated() {
        for (Trip trip : createdTrips) {
            jdbc.update("delete from booking where trip_id = ?", trip.getId());
        }
        for (UUID userId : touristUserIds) {
            jdbc.update("delete from itinerary where user_id = ?", userId);
        }
        for (Trip trip : createdTrips) {
            trips.deleteById(trip.getId());
        }
        drivers.deleteAllById(driverIds);
        tourists.deleteAllById(touristUserIds);
        operators.deleteAllById(operatorUserIds);
        admins.deleteAllById(adminUserIds);
        List<UUID> allUserIds = new ArrayList<>();
        allUserIds.addAll(touristUserIds);
        allUserIds.addAll(operatorUserIds);
        allUserIds.addAll(adminUserIds);
        users.deleteAllById(allUserIds);
        for (Trip trip : createdTrips) {
            vehicles.deleteById(trip.getVehicle().getId());
            hubs.deleteById(trip.getHub().getId());
            companies.deleteById(trip.getCompany().getId());
        }
        clearTracking();
    }

    /** Forgets tracked entities after a test ends (used by {@link ApiTestResetExtension}). */
    public void clearTracking() {
        createdTrips.clear();
        driverIds.clear();
        touristUserIds.clear();
        operatorUserIds.clear();
        adminUserIds.clear();
    }
}
