package ua.tqs.joyride.integration.api;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * The OpenAPI document is published, so the web UI team can see the API. Swagger UI is served by its own container
 * (docker-compose.yaml, http://localhost/swagger/), never by the backend: its JavaScript stays out of the production
 * image.
 */
@ApiIntegrationTest
@Transactional
class OpenApiIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Test
    void openApiDocumentIsPublished() throws Exception {
        mvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.openapi", startsWith("3.")))
            .andExpect(jsonPath("$.info.title").exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/swagger-ui.html", "/swagger-ui/index.html"})
    void theBackendDoesNotServeSwaggerUi(String path) throws Exception {
        mvc.perform(fixtures.as(fixtures.admin(), get(path)))
            .andExpect(status().isNotFound());
    }
}
