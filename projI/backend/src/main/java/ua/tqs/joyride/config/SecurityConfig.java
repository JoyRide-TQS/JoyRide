package ua.tqs.joyride.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import ua.tqs.joyride.security.KeycloakRoleConverter;

/**
 * The API is an OAuth 2 resource server: every request under {@code /api/**} needs a bearer access token
 * issued by Keycloak ({@code spring.security.oauth2.resourceserver.jwt.*}). Sign-up and login happen
 * on Keycloak's own pages, so the backend never sees passwords.
 * Role checks go on the endpoints, with {@code @PreAuthorize("hasRole('ADMIN')")} and similar.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Paths open without a token: API documentation, health check (used by CI) and the error page. */
    private static final String[] PUBLIC_PATHS = {
        "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/actuator/health", "/error"
    };

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            // CORS rules come from CorsConfig (Spring MVC); preflight requests are answered before authentication.
            .cors(Customizer.withDefaults())
            // Safe to disable: the API is stateless and authenticated by bearer tokens, never by cookies.
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC_PATHS).permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRoleConverter());
        return converter;
    }
}
