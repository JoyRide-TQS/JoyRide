package ua.tqs.joyride.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.servlet.HandlerExceptionResolver;

import ua.tqs.joyride.controller.payment.StripeWebhookController;
import ua.tqs.joyride.security.KeycloakJwtRoleConverter;

/**
 * The API is an OAuth 2 resource server: every request under {@code /api/**} needs a bearer access token
 * issued by Keycloak ({@code spring.security.oauth2.resourceserver.jwt.*}). Sign-up and login happen
 * on Keycloak's own pages, so the backend never sees passwords.
 * Role checks go on the endpoints, with {@code @PreAuthorize("hasRole('ADMIN')")} and similar.
 * <p>
 * Requests refused by the security filters (no or invalid token, missing CSRF token) never reach a controller;
 * their errors are passed to the {@code GlobalExceptionHandler}, so the client gets the same problem detail
 * (title and message) as for any other error, not only a status code. A change without a bearer token, refused by
 * the CSRF check, gets 401 like any other request without a token.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /**
     * Paths open without a token: API documentation, health check (used by CI), metrics (scraped by Prometheus inside
     * the Docker network; the deployed proxy never forwards {@code /actuator}) and the error page. Stripe's webhook
     * ({@code POST}) is open too, see {@link StripeWebhookController}.
     */
    private static final String[] PUBLIC_PATHS = {
        "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/actuator/health", "/actuator/prometheus", "/error"
    };

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) throws Exception {
        AuthenticationEntryPoint entryPoint = problemDetailEntryPoint(exceptionResolver);
        AccessDeniedHandler accessDeniedHandler = problemDetailAccessDeniedHandler(exceptionResolver, entryPoint);
        http
            // CORS rules come from CorsConfig (Spring MVC); preflight requests are answered before authentication.
            .cors(Customizer.withDefaults())
            // CSRF protection stays on. The resource server skips it only for requests with a bearer token,
            // which a browser never adds by itself (unlike cookies), so they cannot be forged by another site.
            // Stripe's webhook carries no token and no CSRF token: its Stripe-Signature header proves who sent it.
            .csrf(csrf -> csrf.ignoringRequestMatchers(StripeWebhookController.PATH))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC_PATHS).permitAll()
                .requestMatchers(HttpMethod.POST, StripeWebhookController.PATH).permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(accessDeniedHandler))
            .oauth2ResourceServer(oauth2 -> oauth2
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(accessDeniedHandler)
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    /** 401: keeps the standard {@code WWW-Authenticate: Bearer ...} header and adds the problem detail body. */
    static AuthenticationEntryPoint problemDetailEntryPoint(HandlerExceptionResolver exceptionResolver) {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            bearer.commence(request, response, exception);
            exceptionResolver.resolveException(request, response, null, exception);
        };
    }

    /**
     * 403: keeps the standard {@code WWW-Authenticate} header for bearer tokens and adds the problem detail body.
     * A change refused by the CSRF check never carried a bearer token (those skip the check), so nobody is logged
     * in: it gets the 401 of the entry point instead, as any other request without a token (SCRUM-52, AC12).
     */
    static AccessDeniedHandler problemDetailAccessDeniedHandler(HandlerExceptionResolver exceptionResolver,
            AuthenticationEntryPoint entryPoint) {
        BearerTokenAccessDeniedHandler bearer = new BearerTokenAccessDeniedHandler();
        return (request, response, exception) -> {
            if (exception instanceof CsrfException) {
                entryPoint.commence(request, response,
                        new InsufficientAuthenticationException("No bearer token", exception));
                return;
            }
            bearer.handle(request, response, exception);
            exceptionResolver.resolveException(request, response, null, exception);
        };
    }

    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakJwtRoleConverter());
        return converter;
    }
}
