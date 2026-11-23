package ua.tqs.joyride.integration.api;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.config.SecurityConfig;
import ua.tqs.joyride.exception.AuthenticationRequiredException;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;

/**
 * Every error reaches the client as an RFC 9457 problem detail with the right status, without leaking internals.
 * The user is mocked (no bearer token), so changes carry a CSRF token, as CSRF protection is on.
 */
@WebMvcTest(GlobalExceptionHandlerIT.FailingController.class)
@Import({SecurityConfig.class, GlobalExceptionHandlerIT.FailingController.class})
@WithMockUser
class GlobalExceptionHandlerIT {

    private static final String BASE = "/api/v1/test-errors";

    @Autowired
    private MockMvc mvc;

    @Test
    void missingResourceIsNotFound() throws Exception {
        mvc.perform(get(BASE + "/not-found"))
            .andExpect(status().isNotFound())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.title").value("Resource not found"))
            .andExpect(jsonPath("$.detail").value("Vehicle VH-0001 not found"))
            .andExpect(jsonPath("$.instance").value(BASE + "/not-found"));
    }

    @Test
    void brokenBusinessRuleIsUnprocessable() throws Exception {
        mvc.perform(get(BASE + "/business-rule"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Business rule violated"))
            .andExpect(jsonPath("$.detail").value("The hub has no free space"));
    }

    @Test
    void missingLoginIsUnauthorized() throws Exception {
        mvc.perform(get(BASE + "/unauthenticated"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Authentication required"))
            .andExpect(jsonPath("$.detail").value("You must be logged in to use this resource."));
    }

    @Test
    void dataOfAnotherCompanyIsForbidden() throws Exception {
        mvc.perform(get(BASE + "/forbidden"))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Access denied"))
            .andExpect(jsonPath("$.detail").value("The hub belongs to another company."));
    }

    @Test
    void duplicateResourceIsAConflict() throws Exception {
        mvc.perform(get(BASE + "/duplicate"))
            .andExpect(status().isConflict())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Duplicate resource"))
            .andExpect(jsonPath("$.detail").value("A hub named Aveiro Hub already exists in your company."));
    }

    @Test
    void databaseConstraintIsAConflictWithoutSqlDetails() throws Exception {
        mvc.perform(get(BASE + "/conflict"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.title").value("Data conflict"))
            .andExpect(jsonPath("$.detail").value("The request conflicts with existing data."))
            .andExpect(content().string(not(containsString("users_email_key"))));
    }

    @Test
    void missingLoginInTheCodeIsUnauthorized() throws Exception {
        mvc.perform(get(BASE + "/not-authenticated"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Not authenticated"));
    }

    @Test
    void unexpectedErrorIsAServerErrorWithoutInternalDetails() throws Exception {
        mvc.perform(get(BASE + "/unexpected"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.title").value("Unexpected error"))
            .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
            .andExpect(content().string(not(containsString("secret internal state"))));
    }

    @Test
    void invalidBodyListsEachInvalidField() throws Exception {
        mvc.perform(post(BASE + "/validated").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"\", \"seats\": 0}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Invalid request"))
            .andExpect(jsonPath("$.errors", aMapWithSize(2)))
            .andExpect(jsonPath("$.errors.name").value("must not be blank"))
            .andExpect(jsonPath("$.errors.seats").value("must be greater than 0"));
    }

    @Test
    void validBodyIsAccepted() throws Exception {
        mvc.perform(post(BASE + "/validated").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Tour\", \"seats\": 2}"))
            .andExpect(status().isOk());
    }

    /** A constraint on a query parameter (e.g. a maximum length) is a 400 that names the parameter. */
    @Test
    void invalidQueryParameterNamesTheParameter() throws Exception {
        mvc.perform(get(BASE + "/validated-param").param("name", "abcd"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Invalid request"))
            .andExpect(jsonPath("$.detail").value("name: size must be between 0 and 3"))
            .andExpect(jsonPath("$.errors.name").value("size must be between 0 and 3"));
    }

    @Test
    void validQueryParameterIsAccepted() throws Exception {
        mvc.perform(get(BASE + "/validated-param").param("name", "abc")).andExpect(status().isOk());
    }

    @Test
    void malformedJsonIsABadRequest() throws Exception {
        mvc.perform(post(BASE + "/validated").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{not json"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(400));
    }

    /** A value outside a fixed list names the field and the accepted values, without echoing the value sent. */
    @Test
    void valueOutsideAFixedListNamesTheFieldAndTheAcceptedValues() throws Exception {
        mvc.perform(post(BASE + "/validated").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Tour\", \"seats\": 2, \"level\": \"EXTREME\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Invalid request"))
            .andExpect(jsonPath("$.errors", aMapWithSize(1)))
            .andExpect(jsonPath("$.errors.level").value("must be one of: EASY, HARD"))
            .andExpect(content().string(not(containsString("EXTREME"))));
    }

    @Test
    void valueOfTheWrongTypeNamesTheField() throws Exception {
        mvc.perform(post(BASE + "/validated").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Tour\", \"seats\": \"many\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.errors.seats").value("has an invalid value"));
    }

    @Test
    void validValueOfAFixedListIsAccepted() throws Exception {
        mvc.perform(post(BASE + "/validated").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Tour\", \"seats\": 2, \"level\": \"HARD\"}"))
            .andExpect(status().isOk());
    }

    @Test
    void unsupportedMethodKeepsItsStandardStatus() throws Exception {
        mvc.perform(post(BASE + "/not-found").with(csrf()))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    /** A path with no endpoint answers a 404 with a fixed message that does not echo the path. */
    @Test
    void unknownEndpointIsNotFoundWithAMessage() throws Exception {
        mvc.perform(get("/api/v1/no-such-endpoint"))
            .andExpect(status().isNotFound())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.title").value("Endpoint not found"))
            .andExpect(jsonPath("$.detail").value("There is no endpoint at this address."));
    }

    enum TestLevel { EASY, HARD }

    record TestRequest(@NotBlank String name, @Positive int seats, TestLevel level) {
    }

    /** Test-only endpoints that fail on purpose; nested, so the application never scans it. */
    @RestController
    @RequestMapping(BASE)
    static class FailingController {

        @GetMapping("/not-found")
        void notFound() {
            throw new ResourceNotFoundException("Vehicle VH-0001 not found");
        }

        @GetMapping("/business-rule")
        void businessRule() {
            throw new BusinessRuleException("The hub has no free space");
        }

        @GetMapping("/unauthenticated")
        void unauthenticated() {
            throw new AuthenticationRequiredException();
        }

        @GetMapping("/forbidden")
        void forbidden() {
            throw new ForbiddenException("The hub belongs to another company.");
        }

        @GetMapping("/duplicate")
        void duplicate() {
            throw new DuplicateResourceException("A hub named Aveiro Hub already exists in your company.");
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new DataIntegrityViolationException("duplicate key value violates unique constraint \"users_email_key\"");
        }

        @GetMapping("/not-authenticated")
        void notAuthenticated() {
            throw new AuthenticationCredentialsNotFoundException("No access token in this request.");
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("secret internal state");
        }

        @PostMapping("/validated")
        void validated(@Valid @RequestBody TestRequest request) {
            // only the validation of the body is under test
        }

        @GetMapping("/validated-param")
        void validatedParam(@RequestParam @Size(max = 3) String name) {
            // only the validation of the parameter is under test
        }
    }
}
