package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of the fleet and vehicle state changes (SCRUM-51): {@code /api/v1/vehicles}. State-transition rules are
 * unit-tested in {@code VehicleServiceTest}; here we check listing, company scoping, state persistence, validation,
 * error mapping and security.
 */
@ApiIntegrationTest
@Transactional
class VehicleControllerIT {

    private static final String VEHICLES = "/api/v1/vehicles";
    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    private Company companyA;
    private Company companyB;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void listsAndShowsOnlyTheOperatorsCompanysFleet() throws Exception {
        Vehicle kart = vehicle(companyA, "VH-0002", VehicleState.AVAILABLE);
        Vehicle tuktuk = vehicle(companyA, "VH-0001", VehicleState.INACTIVE);
        vehicle(companyB, "VH-0000", VehicleState.AVAILABLE);

        mvc.perform(fixtures.as(operatorA, get(VEHICLES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(tuktuk.getId().toString(), kart.getId().toString())))
            .andExpect(jsonPath("$[*].code", contains("VH-0001", "VH-0002")))
            .andExpect(jsonPath("$[*].state", contains("INACTIVE", "AVAILABLE")));

        mvc.perform(fixtures.as(operatorA, get(VEHICLES + "/" + kart.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value("VH-0002"))
            .andExpect(jsonPath("$.energyLevel").value(87.5));
    }

    /** SCRUM-264: the telemetry's lock state and fault, shown to the operator; the vehicle keeps its state. */
    @Test
    void showsTheTelemetryAndFaultOfAVehicle() throws Exception {
        Vehicle tukTuk = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);
        tukTuk.setLocked(true);
        tukTuk.setFault("FLAT_TIRE", FaultSeverity.WARNING, Instant.parse("2026-06-01T10:14:00Z"));
        vehicles.save(tukTuk);
        Vehicle quiet = vehicle(companyA, "VH-0002", VehicleState.AVAILABLE);
        quiet.setLastTelemetryAt(null);
        vehicles.save(quiet);

        mvc.perform(fixtures.as(operatorA, get(VEHICLES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].state").value("AVAILABLE"))
            .andExpect(jsonPath("$[0].lastTelemetryAt").value("2026-06-01T10:15:30.123456Z"))
            .andExpect(jsonPath("$[0].locked").value(true))
            .andExpect(jsonPath("$[0].faultCode").value("FLAT_TIRE"))
            .andExpect(jsonPath("$[0].faultSeverity").value("WARNING"))
            .andExpect(jsonPath("$[0].faultSince").value("2026-06-01T10:14:00Z"))
            .andExpect(jsonPath("$[1].lastTelemetryAt").value(nullValue()))
            .andExpect(jsonPath("$[1].locked").value(nullValue()))
            .andExpect(jsonPath("$[1].faultCode").value(nullValue()));
    }

    @Test
    void activatesAndDeactivatesAVehicle() throws Exception {
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.INACTIVE);

        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + vehicle.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"AVAILABLE\"}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("AVAILABLE"));
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);

        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + vehicle.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"INACTIVE\"}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("INACTIVE"));
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.INACTIVE);
    }

    @Test
    void refusesDisallowedStateTransitionWithProblemDetail() throws Exception {
        Vehicle reserved = vehicle(companyA, "VH-0001", VehicleState.RESERVED);

        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + reserved.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"INACTIVE\"}")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value(
                "Only an available vehicle can be deactivated; this vehicle is RESERVED."));

        assertThat(stateOf(reserved)).isEqualTo(VehicleState.RESERVED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"state\": \"FLYING\"}"})
    void refusesInvalidStatePayloads(String payload) throws Exception {
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + vehicle.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content(payload)))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void enforcesCompanyOwnershipAndNotFound() throws Exception {
        Vehicle theirs = vehicle(companyB, "VH-0001", VehicleState.AVAILABLE);

        mvc.perform(fixtures.as(operatorA, get(VEHICLES + "/" + theirs.getId())))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + theirs.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"INACTIVE\"}")))
            .andExpect(status().isForbidden());
        mvc.perform(fixtures.as(operatorA, put(VEHICLES + "/" + UUID.randomUUID() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"INACTIVE\"}")))
            .andExpect(status().isNotFound());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        mvc.perform(get(VEHICLES)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(VEHICLES))).andExpect(status().isForbidden());
    }

    private Vehicle vehicle(Company company, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, null);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.KART).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(vehicle);
    }

    private VehicleState stateOf(Vehicle vehicle) {
        return vehicleStatuses.findById(vehicles.findById(vehicle.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }
}
