package ua.tqs.joyride.support;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Access tokens shaped like the ones Keycloak issues for the web UI (realm joyride), for tests that replace
 * the signature check. Synthetic data only.
 */
public final class KeycloakTokens {

    /** Birth date of an adult, for tokens where the age does not matter (BR1). */
    public static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 3, 1);

    private KeycloakTokens() {
    }

    /** A token of the user {@code sub} with one JoyRide realm role, valid for 5 minutes. */
    public static Jwt accessToken(String sub, String email, LocalDate birthDate, String role) {
        return Jwt.withTokenValue("token-" + sub)
            .header("alg", "RS256")
            .subject(sub)
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(300))
            .claim("email", email)
            .claim("given_name", "Test")
            .claim("family_name", "User")
            .claim("birthdate", birthDate.toString())
            .claim("realm_access", Map.of("roles", List.of("offline_access", "default-roles-joyride", role)))
            .build();
    }
}
