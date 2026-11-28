package ua.tqs.joyride.integration.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * The whole security chain with Keycloak-shaped access tokens: only the signature check is replaced
 * (the {@link JwtDecoder} is mocked), so the role mapping of SecurityConfig is the real one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, SecurityIT.RoleRestrictedController.class})
class SecurityIT {

    private static final String ME = "/api/v1/users/me";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private OperatorRepository operators;

    @Autowired
    private AdminRepository admins;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mvc.perform(get(ME))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Not authenticated"))
            .andExpect(jsonPath("$.detail").value("Log in to do this."));
    }

    /** Without a token, an unknown path is refused before routing, so it does not reveal which endpoints exist. */
    @Test
    void unknownEndpointWithoutTokenIsUnauthorizedWithAMessage() throws Exception {
        mvc.perform(get("/api/v1/no-such-endpoint"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("Log in to do this."));
    }

    @Test
    void unknownEndpointWithTokenIsNotFoundWithAMessage() throws Exception {
        mvc.perform(as(UUID.randomUUID().toString(), "TOURIST", get("/api/v1/no-such-endpoint")))
            .andExpect(status().isNotFound())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Endpoint not found"))
            .andExpect(jsonPath("$.detail").value("There is no endpoint at this address."));
    }

    @Test
    void invalidTokenIsUnauthorized() throws Exception {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("expired"));

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer error=\"invalid_token\"")))
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Not authenticated"));
    }

    @Test
    void apiDocumentationAndHealthNeedNoToken() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void touristWhoJustSignedUpGetsAnAccountWithTheirRole() throws Exception {
        String sub = UUID.randomUUID().toString();

        mvc.perform(as(sub, "TOURIST", get(ME)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(sub + "@example.test"))
            .andExpect(jsonPath("$.firstName").value("Test"))
            .andExpect(jsonPath("$.roles", contains("TOURIST")));

        User user = users.findByExternalId(sub).orElseThrow();
        assertThat(tourists.existsById(user.getId())).isTrue();
    }

    @Test
    void loggingInAgainReturnsTheSameAccount() throws Exception {
        String sub = UUID.randomUUID().toString();
        mvc.perform(as(sub, "TOURIST", get(ME))).andExpect(status().isOk());
        long count = users.count();

        mvc.perform(as(sub, "TOURIST", get(ME)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(users.findByExternalId(sub).orElseThrow().getId().toString()));

        assertThat(users.count()).isEqualTo(count);
    }

    @Test
    void operatorGetsTheirRoleAndAnOperatorProfileOnly() throws Exception {
        String sub = UUID.randomUUID().toString();

        mvc.perform(as(sub, "OPERATOR", get(ME)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", contains("OPERATOR")));

        User user = users.findByExternalId(sub).orElseThrow();
        assertThat(operators.existsById(user.getId())).isTrue();
        assertThat(tourists.existsById(user.getId())).isFalse();
        assertThat(admins.existsById(user.getId())).isFalse();
    }

    @Test
    void adminGetsTheirRoleAndAnAdminProfileOnly() throws Exception {
        String sub = UUID.randomUUID().toString();

        mvc.perform(as(sub, "ADMIN", get(ME)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", contains("ADMIN")));

        User user = users.findByExternalId(sub).orElseThrow();
        assertThat(admins.existsById(user.getId())).isTrue();
        assertThat(tourists.existsById(user.getId())).isFalse();
        assertThat(operators.existsById(user.getId())).isFalse();
    }

    @Test
    void endpointOfAnotherRoleIsForbidden() throws Exception {
        mvc.perform(as(UUID.randomUUID().toString(), "TOURIST", get("/api/v1/test-admin-area")))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Access denied"));
    }

    @Test
    void endpointOfTheUsersRoleIsAllowed() throws Exception {
        mvc.perform(as(UUID.randomUUID().toString(), "ADMIN", get("/api/v1/test-admin-area")))
            .andExpect(status().isOk());
    }

    /** CSRF protection is on, but requests authenticated by a bearer token need no CSRF token. */
    @Test
    void changeWithBearerTokenNeedsNoCsrfToken() throws Exception {
        mvc.perform(as(UUID.randomUUID().toString(), "ADMIN", post("/api/v1/test-admin-area")))
            .andExpect(status().isOk());
    }

    /**
     * A change without a bearer token (e.g. a forged form relying on cookies) is refused by the CSRF check, and
     * answered like any other request without a token: nobody is logged in (SCRUM-52, AC12).
     */
    @Test
    void changeWithoutBearerTokenIsRefused() throws Exception {
        mvc.perform(post("/api/v1/test-admin-area"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Not authenticated"))
            .andExpect(jsonPath("$.detail").value("Log in to do this."));
    }

    @Test
    void minorWhoSignedUpGetsNoAccount() throws Exception {
        String sub = UUID.randomUUID().toString();
        LocalDate seventeen = LocalDate.now(ClockConfig.PLATFORM_ZONE).minusYears(17);

        mvc.perform(as(sub, "TOURIST", seventeen, get(ME)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("Tourists must be at least 18 years old to register."));

        assertThat(users.findByExternalId(sub)).isEmpty();
    }

    /** Sends a bearer token that the mocked decoder turns into a Keycloak access token with this realm role. */
    private MockHttpServletRequestBuilder as(String sub, String role, MockHttpServletRequestBuilder request) {
        return as(sub, role, KeycloakTokens.ADULT_BIRTH_DATE, request);
    }

    private MockHttpServletRequestBuilder as(
            String sub, String role, LocalDate birthDate, MockHttpServletRequestBuilder request) {
        Jwt jwt = KeycloakTokens.accessToken(sub, sub + "@example.test", birthDate, role);
        when(jwtDecoder.decode(jwt.getTokenValue())).thenReturn(jwt);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue());
    }

    /** Test-only endpoint restricted to admins; nested, so the application never scans it. */
    @RestController
    static class RoleRestrictedController {

        @GetMapping("/api/v1/test-admin-area")
        @PreAuthorize("hasRole('ADMIN')")
        String adminArea() {
            return "ok";
        }

        @PostMapping("/api/v1/test-admin-area")
        @PreAuthorize("hasRole('ADMIN')")
        String changeAdminArea() {
            return "changed";
        }
    }
}
