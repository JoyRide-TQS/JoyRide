package ua.tqs.joyride.integration.api.operator;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of the vehicle form's choices (SCRUM-52): vehicle types (from the {@code type} table seeded by Flyway),
 * energy types and licence categories, for operators.
 */
@ApiIntegrationTest
class VehicleOptionControllerIT {

    private static final String VEHICLE_TYPES = "/api/v1/vehicle-types";
    private static final String ENERGY_TYPES = "/api/v1/energy-types";
    private static final String LICENCE_CATEGORIES = "/api/v1/licence-categories";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Test
    void listsTheVehicleTypesStoredOnThePlatform() throws Exception {
        mvc.perform(as("OPERATOR", get(VEHICLE_TYPES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].value").value(contains("MOLICEIRO", "TUKTUK", "KART", "TOURIST_TRAIN")))
            .andExpect(jsonPath("$[*].label").value(contains("Moliceiro", "Tuk-tuk", "Kart", "Tourist train")));
    }

    @Test
    void listsTheEnergyTypes() throws Exception {
        mvc.perform(as("OPERATOR", get(ENERGY_TYPES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].value").value(contains("ELECTRIC", "DIESEL", "PETROL", "HYBRID")))
            .andExpect(jsonPath("$[0].label").value("Electric"));
    }

    @Test
    void listsTheLicenceCategoriesInTheirOrder() throws Exception {
        mvc.perform(as("OPERATOR", get(LICENCE_CATEGORIES)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].value").value(contains("AM", "A1", "A2", "A", "B", "C", "D", "BOAT")))
            .andExpect(jsonPath("$[6].label").value("D – passenger vehicles (buses)"));
    }

    @ParameterizedTest
    @ValueSource(strings = {VEHICLE_TYPES, ENERGY_TYPES, LICENCE_CATEGORIES})
    void requireLoggingIn(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {VEHICLE_TYPES, ENERGY_TYPES, LICENCE_CATEGORIES})
    void areOnlyForOperators(String path) throws Exception {
        mvc.perform(as("TOURIST", get(path)))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mvc.perform(as("ADMIN", get(path))).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return fixtures.as(fixtures.tokenFor(UUID.randomUUID().toString(), role), request);
    }
}
