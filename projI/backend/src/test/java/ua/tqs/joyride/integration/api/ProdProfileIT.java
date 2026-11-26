package ua.tqs.joyride.integration.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import ua.tqs.joyride.TestcontainersConfiguration;

/**
 * The prod profile of the deployed platform (projI/deploy): every address comes from the environment and nothing
 * points to localhost.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@TestPropertySource(properties = {
    "JOYRIDE_PUBLIC_URL=https://joyride.example.test",
    "JOYRIDE_KEYCLOAK_INTERNAL_URL=http://keycloak:8080/auth"
})
@Import(TestcontainersConfiguration.class)
class ProdProfileIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private Environment environment;

    @Test
    void acceptsTokensIssuedByKeycloakUnderThePublicAddress() {
        assertThat(environment.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri"))
                .isEqualTo("https://joyride.example.test/auth/realms/joyride");
        assertThat(environment.getProperty("joyride.cors.allowed-origins")).isEqualTo("https://joyride.example.test");
    }

    @Test
    void reachesKeycloakInsideTheDockerNetwork() {
        assertThat(environment.getProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"))
                .isEqualTo("http://keycloak:8080/auth/realms/joyride/protocol/openid-connect/certs");
        assertThat(environment.getProperty("joyride.keycloak.admin.base-url")).isEqualTo("http://keycloak:8080/auth");
    }

    @Test
    void exposesOnlyTheHealthCheckOfTheActuator() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }
}
