package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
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
import ua.tqs.joyride.support.MutableClock;

/**
 * REST API of the company's rules of use (SCRUM-70): {@code GET/PUT /api/v1/company/rules}, plus representative
 * wiring checks confirming saved rules take effect when creating/changing trips, changing hub hours, and assigning
 * vehicles/drivers.
 */
@ApiIntegrationTest
@Transactional
class RulesOfUseControllerIT {

    private static final String RULES = "/api/v1/company/rules";
    private static final String TRIPS = "/api/v1/company/trips";
    private static final String HUBS = "/api/v1/hubs";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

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

    private Company companyA;
    private Hub hub;
    private Jwt operatorA;
    private Jwt operatorB;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        companyA = companies.save(TestData.company());
        Company companyB = companies.save(TestData.company());
        hub = hubs.save(TestData.hub(companyA, null)); // 09:00 to 19:00
        operatorA = fixtures.operatorOf(companyA);
        operatorB = fixtures.operatorOf(companyB);
    }

    @Test
    void returnsDefaultsSavesUpdatesSingleRowAndScopesPerCompany() throws Exception {
        mvc.perform(fixtures.as(operatorA, get(RULES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.minTripMinutes").value(30))
            .andExpect(jsonPath("$.maxTripMinutes").value(480))
            .andExpect(jsonPath("$.bookingCutoffMinutes").value(30))
            .andExpect(jsonPath("$.paymentHoldMinutes").value(15))
            .andExpect(jsonPath("$.minEnergyLevel").value(30))
            .andExpect(jsonPath("$.turnaroundGapMinutes").value(15));

        putRules(operatorA, rules(60, 240, 45, 10, "40", 20))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.minTripMinutes").value(60))
            .andExpect(jsonPath("$.minEnergyLevel").value(40));

        // Second save updates the same row
        putRules(operatorA, rules(45, 180, 30, 15, "35", 15)).andExpect(status().isOk());
        em.flush();
        assertThat(jdbc.queryForObject("select count(*) from company_rules where company_id = ?", Long.class,
            companyA.getId())).isEqualTo(1);

        // Another company still sees defaults
        mvc.perform(fixtures.as(operatorB, get(RULES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.minTripMinutes").value(30));
    }

    @ParameterizedTest(name = "{0} = {1} is refused")
    @CsvSource({
        "minTripMinutes,       0",
        "maxTripMinutes,       0",
        "bookingCutoffMinutes, -1",
        "paymentHoldMinutes,   0",
        "turnaroundGapMinutes, -1",
        "minEnergyLevel,       -0.01",
        "minEnergyLevel,       100.01"
    })
    void refusesInvalidRuleValues(String field, String value) throws Exception {
        Map<String, Object> body = rules(30, 480, 30, 15, "30", 15);
        body.put(field, new BigDecimal(value));

        putRules(operatorA, body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.errors", hasKey(field)));
    }

    @Test
    void refusesMinAboveMaxAndMissingField() throws Exception {
        putRules(operatorA, rules(481, 480, 30, 15, "30", 15))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("minTripMinutesAtMostMax")));

        Map<String, Object> missing = rules(30, 480, 30, 15, "30", 15);
        missing.remove("paymentHoldMinutes");
        putRules(operatorA, missing)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("paymentHoldMinutes")));
    }

    @Test
    void enforcesCompanyTripDurationAndHubOpeningHoursWhenCreatingOrChangingTrips() throws Exception {
        putRules(operatorA, rules(60, 120, 30, 15, "30", 15)).andExpect(status().isOk());

        // Below company minimum duration (45 min < 60) -> 422
        mvc.perform(fixtures.as(operatorA, post(TRIPS).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(tripBody("2026-12-02T10:00:00Z", "2026-12-02T10:45:00Z")))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("duration")));

        // Outside hub opening hours (ends 19:01 > 19:00) -> 422
        mvc.perform(fixtures.as(operatorA, post(TRIPS).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(tripBody("2026-12-02T17:30:00Z", "2026-12-02T19:01:00Z")))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("opening hours")));

        // Valid trip created, and changing it outside opening hours is also refused
        Trip existing = trip("Lagoon", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", null, null);
        mvc.perform(fixtures.as(operatorA, put(TRIPS + "/" + existing.getId()).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(tripBody("2026-12-02T18:00:00Z", "2026-12-02T19:30:00Z")))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("opening hours")));
    }

    @Test
    void changingHubHoursListsScheduledTripsLeftOutsideWithoutTouchingThem() throws Exception {
        Trip evening = trip("Evening", "2026-12-02T18:00:00Z", "2026-12-02T19:00:00Z", null, null);
        trip("Morning", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", null, null);

        Map<String, Object> body = Map.of(
            "name", hub.getName(), "address", hub.getAddress(), "latitude", hub.getLatitude(),
            "longitude", hub.getLongitude(), "maxVehicles", hub.getMaxVehicles(),
            "openingHours", "09:00", "closingHours", "18:30");

        mvc.perform(fixtures.as(operatorA, put(HUBS + "/" + hub.getId())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scheduledTripsOutsideHours[*].id", contains(evening.getId().toString())));

        assertThat(trips.findById(evening.getId()).orElseThrow().getScheduledEnd())
            .isEqualTo(Instant.parse("2026-12-02T19:00:00Z"));
    }

    @Test
    void appliesCompanyTurnaroundGapAndMinEnergyLevelOnAssignment() throws Exception {
        Vehicle boat = vehicle("BOAT-01", EnergyType.ELECTRIC, "80");
        Vehicle low = vehicle("LOW-01", EnergyType.ELECTRIC, "25");
        Driver driver = drivers.save(TestData.driverWithUniqueLicence(companyA));
        trip("Busy", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", boat, driver);
        Trip next = trip("Next", "2026-12-02T11:15:00Z", "2026-12-02T12:00:00Z", null, null);

        // Increase gap to 20 min and lower min energy to 20%
        putRules(operatorA, rules(30, 480, 30, 15, "20", 20)).andExpect(status().isOk());

        // 15 min gap is now refused for boat
        assign(next, boat.getId()).andExpect(status().isUnprocessableContent());
        mvc.perform(fixtures.as(operatorA, get(TRIPS + "/" + next.getId() + "/assignable-vehicles")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].code", contains("LOW-01")));

        // 25% electric vehicle is now accepted (>= 20%)
        assign(next, low.getId()).andExpect(status().isOk());
    }

    @Test
    void requiresAnOperatorWithACompany() throws Exception {
        mvc.perform(get(RULES)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(RULES))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(fixtures.operatorWithoutCompany(), get(RULES))).andExpect(status().isForbidden());
    }

    private ResultActions putRules(Jwt operator, Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operator, put(RULES)
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private ResultActions assign(Trip trip, UUID vehicleId) throws Exception {
        return mvc.perform(fixtures.as(operatorA, put(TRIPS + "/" + trip.getId() + "/assignment")
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(Map.of("vehicleId", vehicleId.toString())))));
    }

    private static Map<String, Object> rules(int minTrip, int maxTrip, int cutoff, int hold, String energy, int gap) {
        Map<String, Object> rules = new HashMap<>();
        rules.put("minTripMinutes", minTrip);
        rules.put("maxTripMinutes", maxTrip);
        rules.put("bookingCutoffMinutes", cutoff);
        rules.put("paymentHoldMinutes", hold);
        rules.put("minEnergyLevel", new BigDecimal(energy));
        rules.put("turnaroundGapMinutes", gap);
        return rules;
    }

    private Map<String, Object> tripBody(String start, String end) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Ria by boat");
        body.put("hubId", hub.getId().toString());
        body.put("route", List.of(
            Map.of("name", "Canal Central", "latitude", 40.6411, "longitude", -8.6536),
            Map.of("name", "Costa Nova", "latitude", 40.6119, "longitude", -8.7517)));
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        body.put("capacity", 10);
        body.put("pricePerSeat", new BigDecimal("15.00"));
        return body;
    }

    private Vehicle vehicle(String code, EnergyType energyType, String energyLevel) {
        Vehicle vehicle = TestData.vehicle(companyA, hub);
        vehicle.setCode(code);
        vehicle.setEnergyType(energyType);
        vehicle.setEnergyLevel(new BigDecimal(energyLevel));
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        return vehicles.save(vehicle);
    }

    private Trip trip(String title, String start, String end, Vehicle vehicle, Driver driver) {
        Trip trip = TestData.trip(companyA, hub, vehicle);
        trip.setTitle(title);
        trip.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        trip.setScheduledStart(Instant.parse(start));
        trip.setScheduledEnd(Instant.parse(end));
        trip.setCapacity(10);
        trip.setDriver(driver);
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(trip);
    }
}
