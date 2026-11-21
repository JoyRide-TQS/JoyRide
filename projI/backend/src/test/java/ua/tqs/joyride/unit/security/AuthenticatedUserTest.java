package ua.tqs.joyride.unit.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import ua.tqs.joyride.security.AuthenticatedUser;
import ua.tqs.joyride.security.Role;

class AuthenticatedUserTest {

    @Test
    void readsTheUserFromTheKeycloakClaims() {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none")
            .subject("kc-42")
            .claim("email", "tourist@example.test")
            .claim("given_name", "Test")
            .claim("family_name", "Tourist")
            .claim("birthdate", "1990-03-01")
            .claim("realm_access", Map.of("roles", List.of("TOURIST")))
            .build();

        AuthenticatedUser user = AuthenticatedUser.from(token);

        assertThat(user.externalId()).isEqualTo("kc-42");
        assertThat(user.email()).isEqualTo("tourist@example.test");
        assertThat(user.firstName()).isEqualTo("Test");
        assertThat(user.lastName()).isEqualTo("Tourist");
        assertThat(user.birthDate()).isEqualTo(LocalDate.of(1990, 3, 1));
        assertThat(user.roles()).containsExactly(Role.TOURIST);
    }

    @Test
    void missingOptionalClaimsAreNull() {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none").subject("kc-42").build();

        AuthenticatedUser user = AuthenticatedUser.from(token);

        assertThat(user.email()).isNull();
        assertThat(user.firstName()).isNull();
        assertThat(user.lastName()).isNull();
        assertThat(user.birthDate()).isNull();
        assertThat(user.roles()).isEmpty();
    }

    @Test
    void birthDateThatIsNotAnIsoDateIsTreatedAsMissing() {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none").subject("kc-42")
            .claim("birthdate", "01/03/1990")
            .build();

        assertThat(AuthenticatedUser.from(token).birthDate()).isNull();
    }
}
