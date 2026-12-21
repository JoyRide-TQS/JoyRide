package ua.tqs.joyride.integration.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * The whole security chain with Keycloak-shaped access tokens: only the signature check is replaced
 * ({@code IssuedTokens}), so the role mapping, CSRF rules and {@code /api/v1/users/me} provisioning are real.
 */
@ApiIntegrationTest
@Transactional
class SecurityIT {

    private static final String ME = "/api/v1/users/me";
    private static final String ADMIN_COMPANIES = "/api/v1/companies";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private UserRepository users;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private OperatorRepository operators;

    @Autowired
    private AdminRepository admins;

    @Test
    void unauthenticatedAndInvalidTokenRequestsAreUnauthorizedWithProblemDetail() throws Exception {
        mvc.perform(get(ME))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Not authenticated"))
            .andExpect(jsonPath("$.detail").value("Log in to do this."));

        // Unknown path without token is refused before routing
        mvc.perform(get("/api/v1/no-such-endpoint"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("Log in to do this."));

        // Unknown / invalid bearer token
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer error=\"invalid_token\"")))
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void unknownEndpointWithValidTokenIsNotFoundAndPublicPathsNeedNoToken() throws Exception {
        Jwt tourist = fixtures.tokenFor(UUID.randomUUID().toString(), "TOURIST");
        mvc.perform(fixtures.as(tourist, get("/api/v1/no-such-endpoint")))
            .andExpect(status().isNotFound())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Endpoint not found"));

        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"TOURIST", "OPERATOR", "ADMIN"})
    void provisionsMatchingProfileOncePerRole(String role) throws Exception {
        String sub = UUID.randomUUID().toString();
        Jwt token = fixtures.tokenFor(sub, role);

        mvc.perform(fixtures.as(token, get(ME)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(sub + "@example.test"))
            .andExpect(jsonPath("$.roles", contains(role)));

        long countAfterFirst = users.count();
        User user = users.findByExternalId(sub).orElseThrow();
        assertThat(tourists.existsById(user.getId())).isEqualTo("TOURIST".equals(role));
        assertThat(operators.existsById(user.getId())).isEqualTo("OPERATOR".equals(role));
        assertThat(admins.existsById(user.getId())).isEqualTo("ADMIN".equals(role));

        // Second call returns the same account without duplicating
        mvc.perform(fixtures.as(token, get(ME)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(user.getId().toString()));
        assertThat(users.count()).isEqualTo(countAfterFirst);
    }

    @Test
    void enforcesRoleAuthorizationAndCsrfBearerExemption() throws Exception {
        Jwt tourist = fixtures.tourist();
        Jwt admin = fixtures.admin();

        mvc.perform(fixtures.as(tourist, get(ADMIN_COMPANIES)))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Access denied"));

        mvc.perform(fixtures.as(admin, get(ADMIN_COMPANIES))).andExpect(status().isOk());

        // Bearer-authenticated mutation skips CSRF; unauthenticated mutation gets 401
        mvc.perform(fixtures.as(tourist, post("/api/v1/itineraries")
                .contentType(MediaType.APPLICATION_JSON).content("{\"seats\": 1}")))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/itineraries")
                .contentType(MediaType.APPLICATION_JSON).content("{\"seats\": 1}"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
            .andExpect(jsonPath("$.detail").value("Log in to do this."));
    }

    /** Every operator controller refuses other roles before its service runs (SCRUM-472, REV-12). */
    @ParameterizedTest
    @ValueSource(strings = {
        "/api/v1/company/rules",
        "/api/v1/company/trips",
        "/api/v1/drivers",
        "/api/v1/hubs",
        "/api/v1/maintenance-tickets",
        "/api/v1/company/dashboard",
        "/api/v1/companies/00000000-0000-0000-0000-000000000001/revenue",
        "/api/v1/company/trips/00000000-0000-0000-0000-000000000001/assignable-vehicles",
        "/api/v1/vehicles"
    })
    void operatorEndpointsRefuseTouristsAndAdmins(String path) throws Exception {
        for (Jwt other : new Jwt[] {fixtures.tourist(), fixtures.admin()}) {
            mvc.perform(fixtures.as(other, get(path)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("You do not have permission to do this."));
        }
    }

    @Test
    void minorWhoSignedUpGetsNoAccount() throws Exception {
        String sub = UUID.randomUUID().toString();
        LocalDate seventeen = LocalDate.now(ClockConfig.PLATFORM_ZONE).minusYears(17);
        Jwt minor = fixtures.tokenFor(sub, "TOURIST", seventeen);

        mvc.perform(fixtures.as(minor, get(ME)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("Tourists must be at least 18 years old to register."));

        assertThat(users.findByExternalId(sub)).isEmpty();
    }
}
