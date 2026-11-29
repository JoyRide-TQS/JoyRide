package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of assigning a vehicle and a driver to a trip (SCRUM-56): {@code PUT /api/v1/company/trips/{id}/assignment}
 * and {@code GET .../assignable-vehicles|assignable-drivers}. Rules are unit-tested in {@code TripAssignmentRulesTest}
 * and {@code TripAssignmentServiceTest}; concurrent assignment locks live in {@link OperatorConcurrencyIT}.
 */
@ApiIntegrationTest
@Transactional
class TripAssignmentControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private DriverRepository drivers;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Trip trip;
    private Vehicle bus;
    private Driver ana;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        trip = trip(companyA, hubA, "Ria at sunset", START, END);
        bus = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        ana = driver(companyA, "Ana", LocalDate.of(2030, 12, 31), LicenceCategory.B, LicenceCategory.D);
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void assignsDriverThenVehicleAndReservesVehicle() throws Exception {
        putAssignment(trip.getId(), Map.of("driverId", ana.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.driverId").value(ana.getId().toString()))
            .andExpect(jsonPath("$.vehicleId").value(nullValue()))
            .andExpect(jsonPath("$.visibleToTourists").value(false));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);

        putAssignment(trip.getId(), Map.of("vehicleId", bus.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicleId").value(bus.getId().toString()))
            .andExpect(jsonPath("$.vehicleCode").value("BUS-01"))
            .andExpect(jsonPath("$.driverName").value("Ana Sample"))
            .andExpect(jsonPath("$.visibleToTourists").value(true));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void replacingVehicleReleasesPreviousOnlyWhenNoOtherScheduledTripUsesIt() throws Exception {
        Vehicle other = vehicle(companyA, hubA, "BUS-02", VehicleState.AVAILABLE);
        assign(trip, bus, ana).andExpect(status().isOk());

        putAssignment(trip.getId(), Map.of("vehicleId", other.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicleId").value(other.getId().toString()));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
        assertThat(stateOf(other)).isEqualTo(VehicleState.RESERVED);

        // When another scheduled trip uses `other`, replacing it on `trip` keeps `other` RESERVED
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T18:00:00Z"),
            Instant.parse("2026-12-02T19:00:00Z"));
        assign(evening, other, ana).andExpect(status().isOk());
        putAssignment(trip.getId(), Map.of("vehicleId", bus.getId().toString())).andExpect(status().isOk());
        assertThat(stateOf(other)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void checksOverlapQueriesInDatabaseAndAllowsNonOverlappingOrFinishedTrips() throws Exception {
        Trip overlapping = trip(companyA, hubA, "Overlapping", Instant.parse("2026-12-02T17:00:00Z"),
            Instant.parse("2026-12-02T18:00:00Z"));
        assign(overlapping, bus, ana).andExpect(status().isOk());

        Driver rui = driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.D);
        assign(trip, bus, rui)
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", startsWith("The vehicle is already assigned to an overlapping trip")));

        Vehicle bus2 = vehicle(companyA, hubA, "BUS-02", VehicleState.AVAILABLE);
        assign(trip, bus2, ana)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", startsWith("The driver is already assigned to an overlapping trip")));

        // Completed/cancelled trips do not block
        overlapping.setStatus(tripStatuses.findByStatus(TripState.COMPLETED).orElseThrow());
        trips.save(overlapping);
        assign(trip, bus2, ana).andExpect(status().isOk());
    }

    @Test
    void filtersAssignableVehiclesAndDriversByCompanyRulesOverlapAndLicence() throws Exception {
        Vehicle lowEnergy = vehicle(companyA, hubA, "LOW-01", VehicleState.AVAILABLE);
        lowEnergy.setEnergyLevel(new BigDecimal("15"));
        vehicles.save(lowEnergy);
        Vehicle van = vehicle(companyA, hubA, "VAN-01", VehicleState.AVAILABLE);
        van.setLicenceCategory(LicenceCategory.B);
        vehicles.save(van);
        vehicle(companyB, hubs.save(TestData.hub(companyB, null)), "PRT-01", VehicleState.AVAILABLE);
        Driver carOnly = driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B);
        driver(companyB, "Ivo", LocalDate.of(2030, 12, 31), LicenceCategory.D);

        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + trip.getId() + "/assignable-vehicles")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].code", contains("BUS-01", "VAN-01")));

        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + trip.getId() + "/assignable-vehicles")
                .param("driverId", carOnly.getId().toString())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].code", contains("VAN-01")));

        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + trip.getId() + "/assignable-drivers")
                .param("vehicleId", bus.getId().toString())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].firstName", contains("Ana")));
    }

    @Test
    void mapsValidationRuleViolationsOwnershipAndNotFound() throws Exception {
        // 400: neither vehicleId nor driverId
        putAssignment(trip.getId(), Map.of()).andExpect(status().isBadRequest());

        // 422: incompatible licence / non-scheduled trip
        Driver carOnly = driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B);
        assign(trip, bus, carOnly)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", startsWith("The driver's licence does not allow driving this vehicle")));

        // 404: unknown vehicle / trip (checked while trip is still SCHEDULED)
        putAssignment(trip.getId(), Map.of("vehicleId", UUID.randomUUID().toString())).andExpect(status().isNotFound());
        putAssignment(UUID.randomUUID(), Map.of("vehicleId", bus.getId().toString())).andExpect(status().isNotFound());

        // 422: non-scheduled trip
        trip.setStatus(tripStatuses.findByStatus(TripState.CANCELLED).orElseThrow());
        trips.save(trip);
        assign(trip, bus, ana).andExpect(status().isUnprocessableContent());

        // 403: another company's resources
        Hub hubB = hubs.save(TestData.hub(companyB, null));
        Trip theirTrip = trip(companyB, hubB, "Douro", START, END);
        Vehicle theirVehicle = vehicle(companyB, hubB, "PRT-01", VehicleState.AVAILABLE);
        assign(theirTrip, theirVehicle, ana).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + theirTrip.getId() + "/assignable-vehicles")))
            .andExpect(status().isForbidden());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        mvc.perform(get(TRIPS + "/" + trip.getId() + "/assignable-vehicles")).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(TRIPS + "/" + trip.getId() + "/assignable-vehicles")))
            .andExpect(status().isForbidden());
    }

    private ResultActions assign(Trip target, Vehicle vehicle, Driver driver) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vehicleId", vehicle.getId().toString());
        body.put("driverId", driver.getId().toString());
        return putAssignment(target.getId(), body);
    }

    private ResultActions putAssignment(UUID tripId, Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, put(TRIPS + "/" + tripId + "/assignment")
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private Trip trip(Company company, Hub hub, String title, Instant start, Instant end) {
        Trip created = TestData.trip(company, hub, null);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(created);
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

    private Driver driver(Company company, String firstName, LocalDate expiry, LicenceCategory first,
            LicenceCategory... others) {
        Driver driver = TestData.driverWithUniqueLicence(company);
        driver.setFname(firstName);
        driver.setLname("Sample");
        driver.setLicenceCategories(EnumSet.of(first, others));
        driver.setLicenceExpiry(expiry);
        return drivers.save(driver);
    }

    private VehicleState stateOf(Vehicle vehicle) {
        return vehicleStatuses.findById(vehicles.findById(vehicle.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }
}
