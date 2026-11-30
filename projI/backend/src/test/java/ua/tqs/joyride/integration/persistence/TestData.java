package ua.tqs.joyride.integration.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.ServiceOffering;
import ua.tqs.joyride.entity.operator.Vehicle;

/**
 * Builders of synthetic, unsaved entities for persistence tests. No real names or personal data.
 */
public final class TestData {

    /** A fixed instant at microsecond precision, the precision PostgreSQL stores. */
    public static final Instant NOW = Instant.parse("2026-06-01T10:15:30.123456Z");

    private TestData() {
    }

    public static Instant at(long minutesFromNow) {
        return NOW.plus(minutesFromNow, ChronoUnit.MINUTES);
    }

    public static User user() {
        User user = new User();
        user.setExternalId(UUID.randomUUID().toString());
        return user;
    }

    /** A company with a unique name and NIF (both are unique in the database, SCRUM-48). */
    public static Company company() {
        Company company = new Company();
        company.setName("Test Company " + UUID.randomUUID());
        company.setEmail("company-" + UUID.randomUUID() + "@example.test");
        company.setNif(randomNif());
        company.setStripeAccountId("acct_test_0001");
        company.setActive(true);
        return company;
    }

    /** A synthetic 9-digit NIF; the same one twice in a run is very unlikely. */
    public static String randomNif() {
        return String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }

    public static ServiceOffering service(Company company) {
        ServiceOffering service = new ServiceOffering();
        service.setServiceType("Guided tour");
        service.setDescription("Synthetic service for tests");
        service.setCompany(company);
        return service;
    }

    public static Hub hub(Company company, ServiceOffering service) {
        Hub hub = new Hub();
        hub.setName("Test Hub");
        hub.setAddress("1 Test Street");
        hub.setLatitude(new BigDecimal("40.640600"));
        hub.setLongitude(new BigDecimal("-8.653800"));
        hub.setMaxVehicles(10);
        hub.setOpeningHours(LocalTime.of(9, 0));
        hub.setClosingHours(LocalTime.of(19, 0));
        hub.setService(service);
        hub.setCompany(company);
        return hub;
    }

    public static Vehicle vehicle(Company company, Hub hub) {
        Vehicle vehicle = new Vehicle();
        vehicle.setCode("VH-0001");
        vehicle.setEnergyType(EnergyType.ELECTRIC);
        vehicle.setLicenceCategory(LicenceCategory.B);
        vehicle.setSeatCapacity(20);
        vehicle.setDescription("Synthetic vehicle for tests");
        vehicle.setHub(hub);
        vehicle.setLatitude(new BigDecimal("40.641200"));
        vehicle.setLongitude(new BigDecimal("-8.654100"));
        vehicle.setLastTelemetryAt(NOW);
        vehicle.setEnergyLevel(new BigDecimal("87.50"));
        vehicle.setCompany(company);
        return vehicle;
    }

    public static Driver driver(Company company) {
        Driver driver = new Driver();
        driver.setLicenceNumber("TEST-000001");
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.B));
        driver.setLicenceExpiry(LocalDate.of(2030, 12, 31));
        driver.setFname("Test");
        driver.setLname("Driver");
        driver.setCompany(company);
        return driver;
    }

    /**
     * A driver with a licence number of their own, for tests that give several trips of one company a driver (a
     * company registers a licence number only once, BR34).
     */
    public static Driver driverWithUniqueLicence(Company company) {
        Driver driver = driver(company);
        driver.setLicenceNumber("TEST-" + UUID.randomUUID().toString().substring(0, 13).toUpperCase());
        return driver;
    }

    public static Itinerary itinerary(User creator, Company company) {
        Itinerary itinerary = new Itinerary();
        itinerary.setName("Test Itinerary");
        itinerary.setUser(creator);
        itinerary.setCompany(company);
        return itinerary;
    }

    public static Trip trip(Company company, Hub hub, Vehicle vehicle) {
        Trip trip = new Trip();
        trip.setTitle("Test Trip");
        trip.setScheduledStart(at(60));
        trip.setScheduledEnd(at(120));
        trip.setCapacity(20);
        trip.setPrice(new BigDecimal("15.00"));
        trip.setHub(hub);
        trip.setVehicle(vehicle);
        trip.setCompany(company);
        return trip;
    }
}
