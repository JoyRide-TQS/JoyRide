package ua.tqs.joyride.unit.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import ua.tqs.joyride.security.KeycloakJwtRoleConverter;

class KeycloakJwtRoleConverterTest {

    private final KeycloakJwtRoleConverter converter = new KeycloakJwtRoleConverter();

    @Test
    void realmRolesBecomePrefixedAuthorities() {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none").subject("kc-1")
            .claim("realm_access", Map.of("roles", List.of("OPERATOR", "uma_authorization")))
            .build();

        assertThat(converter.convert(token)).extracting(GrantedAuthority::getAuthority)
            .containsExactly("ROLE_OPERATOR");
    }

    @Test
    void tokenWithoutRolesHasNoAuthorities() {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none").subject("kc-1").build();

        assertThat(converter.convert(token)).isEmpty();
    }
}
