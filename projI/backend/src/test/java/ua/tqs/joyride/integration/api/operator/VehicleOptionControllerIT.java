package ua.tqs.joyride.integration.api.operator;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of the vehicle form's choices (SCRUM-52): vehicle types (from the {@code type} table seeded by Flyway),
 * energy types and licence categories, for operators. The whole chain runs; only the token signature check is mocked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class VehicleOptionControllerIT {

    private static final String VEHICLE_TYPES = "/api/v1/vehicle-types";
    private static final String ENERGY_TYPES = "/api/v1/energy-types";
    private static final String LICENCE_CATEGORIES = "/api/v1/licence-categories";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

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
    void listsTheLicenceCategoriesInTheirOrder() throws Exception { // AC4: the platform's list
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

    /** The request carries a Keycloak-shaped access token of a user with this realm role. */
    private MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        String sub = UUID.randomUUID().toString();
        when(jwtDecoder.decode(anyString())).thenReturn(
                KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE, role));
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer token-" + sub);
    }
}
