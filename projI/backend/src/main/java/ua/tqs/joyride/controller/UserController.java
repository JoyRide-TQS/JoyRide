package ua.tqs.joyride.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.CurrentUserResponse;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.UserService;

@RestController
@RequestMapping("/api/v1/users")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
public class UserController {

    private final UserService userService;
    private final CurrentUserProvider currentUserProvider;

    public UserController(UserService userService, CurrentUserProvider currentUserProvider) {
        this.userService = userService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/me")
    @Operation(
        summary = "Account of the logged-in user",
        description = "Returns the user behind the access token and their roles. "
            + "On the first call after signing up in Keycloak, the JoyRide account is created.")
    @ApiResponse(responseCode = "200", description = "The user's account")
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired access token")
    public CurrentUserResponse me() {
        return userService.getCurrentUser(currentUserProvider.authenticatedUser());
    }
}
