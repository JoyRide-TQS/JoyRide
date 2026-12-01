package ua.tqs.joyride.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;

/**
 * Declares the bearer token scheme in the OpenAPI document, so Swagger UI can call secured endpoints
 * with a Keycloak access token ("Authorize" button).
 */
@Configuration
@SecurityScheme(
    name = OpenApiConfig.BEARER_SCHEME,
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
    description = "Access token issued by Keycloak (realm joyride)")
public class OpenApiConfig {

    /** Name to use in {@code @SecurityRequirement(name = ...)} on secured controllers. */
    public static final String BEARER_SCHEME = "bearer-jwt";

    /** RFC 9457 error media type used across OpenAPI {@code @ApiResponse} declarations. */
    public static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;
}
