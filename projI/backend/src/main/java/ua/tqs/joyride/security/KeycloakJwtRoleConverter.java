package ua.tqs.joyride.security;

import java.util.Collection;
import java.util.List;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Turns the Keycloak realm roles of an access token into Spring Security authorities
 * ({@code ROLE_TOURIST}, {@code ROLE_OPERATOR}, {@code ROLE_ADMIN}).
 */
public class KeycloakJwtRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt token) {
        return List.copyOf(Role.fromToken(token).stream()
            .<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
            .toList());
    }
}
