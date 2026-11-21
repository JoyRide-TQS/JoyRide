package ua.tqs.joyride.unit.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import ua.tqs.joyride.security.Role;

class RoleTest {

    @Test
    void readsJoyRideRolesFromRealmAccessAndIgnoresKeycloakOnes() {
        Jwt token = token(Map.of("roles", List.of("offline_access", "TOURIST", "default-roles-joyride", "ADMIN")));

        assertThat(Role.fromToken(token)).containsExactlyInAnyOrder(Role.TOURIST, Role.ADMIN);
    }

    @Test
    void roleNamesAreCaseSensitive() {
        assertThat(Role.fromToken(token(Map.of("roles", List.of("tourist", "Operator"))))).isEmpty();
    }

    @Test
    void tokenWithoutRealmAccessHasNoRoles() {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none").subject("kc-1").build();

        assertThat(Role.fromToken(token)).isEmpty();
    }

    @Test
    void realmAccessWithoutARoleListHasNoRoles() {
        assertThat(Role.fromToken(token(Map.of("roles", "TOURIST")))).isEmpty();
        assertThat(Role.fromToken(token(Map.of()))).isEmpty();
    }

    @Test
    void authorityHasTheSpringSecurityRolePrefix() {
        assertThat(Role.OPERATOR.authority()).isEqualTo("ROLE_OPERATOR");
    }

    private static Jwt token(Map<String, Object> realmAccess) {
        return Jwt.withTokenValue("t").header("alg", "none").subject("kc-1").claim("realm_access", realmAccess).build();
    }
}
