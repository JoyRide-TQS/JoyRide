package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API to register and edit vehicles (SCRUM-52): {@code POST /api/v1/vehicles} and {@code PUT /api/v1/vehicles/{id}}.
 * Business rules are unit-tested in {@code VehicleRegistrationServiceTest}; this checks the HTTP contract, validation,
 * immutable fields, persistence and security.
 */
@ApiIntegrationTest
@Transactional
class VehicleRegistrationControllerIT {

    private static final String VEHICLES = "/api/v1/vehicles";
    private static final String PROBLEM_JSON = "application/problem+json";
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
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Hub hubB;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        hubB = hubs.save(TestData.hub(companyB, null));
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void registersAnInactiveVehicleWithLocationHeader() throws Exception {
        String response = register(registration())
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value("BUS-01"))
            .andExpect(jsonPath("$.type").value("TOURIST_TRAIN"))
            .andExpect(jsonPath("$.energyType").value("DIESEL"))
            .andExpect(jsonPath("$.licenceCategory").value("D"))
            .andExpect(jsonPath("$.seatCapacity").value(30))
            .andExpect(jsonPath("$.hubId").value(hubA.getId().toString()))
            .andExpect(jsonPath("$.state").value("INACTIVE"))
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(response, "$.id");

        assertThat(vehicles.findById(UUID.fromString(id)).orElseThrow().getCompany().getId())
            .isEqualTo(companyA.getId());

        // Description is optional
        Map<String, Object> withoutDescription = registration();
        withoutDescription.put("code", "BUS-02");
        withoutDescription.remove("description");
        register(withoutDescription)
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", containsString(VEHICLES + "/")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"code", "type", "energyType", "licenceCategory", "seatCapacity", "hubId"})
    void refusesRegistrationWithoutARequiredField(String field) throws Exception {
        Map<String, Object> body = registration();
        body.remove(field);

        register(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors", hasKey(field)));
        assertThat(vehicles.count()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "code, '   '",
        "seatCapacity, 0",
        "licenceCategory, pesados",
        "energyType, STEAM",
        "type, SUBMARINE"
    })
    void refusesInvalidFieldValues(String field, String value) throws Exception {
        Map<String, Object> body = registration();
        body.put(field, "seatCapacity".equals(field) ? Integer.valueOf(value) : value);

        register(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        assertThat(vehicles.count()).isZero();
    }

    @Test
    void mapsDuplicateCodeFullHubAndOwnershipErrorsOnRegistration() throws Exception {
        vehicle(companyB, hubB, "BUS-01", VehicleState.AVAILABLE);
        register(registration())
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("already in use")));

        hubA.setMaxVehicles(1);
        hubs.save(hubA);
        vehicle(companyA, hubA, "BUS-00", VehicleState.AVAILABLE);
        Map<String, Object> newCode = registration();
        newCode.put("code", "BUS-02");
        register(newCode)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("full")));

        newCode.put("hubId", hubB.getId().toString());
        register(newCode).andExpect(status().isForbidden());

        newCode.put("hubId", UUID.randomUUID().toString());
        register(newCode).andExpect(status().isNotFound());
    }

    @Test
    void editsAVehicleAndIgnoresImmutableFields() throws Exception {
        Vehicle vehicle = vehicle(companyA, hubA, "BUS-01", VehicleState.INACTIVE);
        Hub otherHubA = hubs.save(secondHubOf(companyA));
        Map<String, Object> body = edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, otherHubA, "Two-seat kart");
        body.put("code", "BUS-99");
        body.put("type", "KART");
        body.put("state", "AVAILABLE");
        body.put("energyLevel", 5);
        body.put("latitude", 41.0);
        body.put("longitude", -8.0);
        body.put("lastTelemetryAt", "2026-01-01T00:00:00Z");

        update(vehicle, body)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value("BUS-01"))
            .andExpect(jsonPath("$.type").value("TOURIST_TRAIN"))
            .andExpect(jsonPath("$.state").value("INACTIVE"))
            .andExpect(jsonPath("$.energyType").value("ELECTRIC"))
            .andExpect(jsonPath("$.licenceCategory").value("B"))
            .andExpect(jsonPath("$.seatCapacity").value(2))
            .andExpect(jsonPath("$.hubId").value(otherHubA.getId().toString()))
            .andExpect(jsonPath("$.energyLevel").value(87.5))
            .andExpect(jsonPath("$.description").value("Two-seat kart"));

        Vehicle stored = vehicles.findById(vehicle.getId()).orElseThrow();
        assertThat(stored.getLatitude()).isEqualByComparingTo("40.641200");
        assertThat(stored.getLastTelemetryAt()).isEqualTo(TestData.NOW);
    }

    @Test
    void refusesInvalidEditReservedHubChangeOtherCompanyAndUnknownVehicle() throws Exception {
        Vehicle reserved = vehicle(companyA, hubA, "BUS-01", VehicleState.RESERVED);
        Hub otherHubA = hubs.save(secondHubOf(companyA));

        Map<String, Object> missingSeats = edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, hubA, null);
        missingSeats.remove("seatCapacity");
        update(reserved, missingSeats)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("seatCapacity")));

        update(reserved, edit(EnergyType.DIESEL, LicenceCategory.D, 30, otherHubA, null))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("reserved or in use")));

        Vehicle theirs = vehicle(companyB, hubB, "PRT-01", VehicleState.AVAILABLE);
        update(theirs, edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, hubB, "Changed"))
            .andExpect(status().isForbidden())
            .andExpect(content().string(not(containsString("PRT-01"))));

        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, hubA, null)))))
            .andExpect(status().isNotFound());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        String payload = JSON.writeValueAsString(registration());
        mvc.perform(post(VEHICLES).contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), post(VEHICLES)
                .contentType(MediaType.APPLICATION_JSON).content(payload)))
            .andExpect(status().isForbidden());
    }

    private Map<String, Object> registration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "BUS-01");
        body.put("type", "TOURIST_TRAIN");
        body.put("energyType", "DIESEL");
        body.put("licenceCategory", "D");
        body.put("seatCapacity", 30);
        body.put("hubId", hubA.getId().toString());
        body.put("description", "Red city train");
        return body;
    }

    private static Map<String, Object> edit(EnergyType energy, LicenceCategory licence, int seats, Hub hub,
            String description) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("energyType", energy.name());
        body.put("licenceCategory", licence.name());
        body.put("seatCapacity", seats);
        body.put("hubId", hub.getId().toString());
        body.put("description", description);
        return body;
    }

    private ResultActions register(Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, post(VEHICLES)
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private ResultActions update(Vehicle vehicle, Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + vehicle.getId())
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private Vehicle vehicle(Company company, Hub hub, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.TOURIST_TRAIN).orElseThrow());
        vehicle.setEnergyType(EnergyType.DIESEL);
        vehicle.setLicenceCategory(LicenceCategory.D);
        vehicle.setSeatCapacity(30);
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(vehicle);
    }

    private static Hub secondHubOf(Company company) {
        Hub hub = TestData.hub(company, null);
        hub.setName("Second Test Hub");
        return hub;
    }
}
