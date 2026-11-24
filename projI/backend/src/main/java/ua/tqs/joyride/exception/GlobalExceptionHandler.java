package ua.tqs.joyride.exception;

import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;

/**
 * Single place where exceptions become HTTP responses, as RFC 9457 problem details
 * ({@code application/problem+json}). Spring MVC's own exceptions (malformed JSON, unsupported method,
 * missing parameter, ...) are handled by {@link ResponseEntityExceptionHandler} with their standard status.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Resource not found", ex.getMessage());
    }

    @ExceptionHandler(BusinessRuleException.class)
    public ProblemDetail handleBusinessRule(BusinessRuleException ex) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Business rule violated", ex.getMessage());
    }

    /** A webhook that cannot be proved to come from Stripe (SCRUM-62). */
    @ExceptionHandler(InvalidWebhookException.class)
    public ProblemDetail handleInvalidWebhook(InvalidWebhookException ex) {
        LOG.warn("Webhook refused: {}", ex.getMessage());
        return problem(HttpStatus.BAD_REQUEST, "Invalid webhook", ex.getMessage());
    }

    /** Stripe could not be reached or refused the request; its details are logged, not sent to the client. */
    @ExceptionHandler(PaymentGatewayException.class)
    public ProblemDetail handlePaymentGateway(PaymentGatewayException ex) {
        LOG.error("Payment gateway error: {}", ex.getMessage(), ex);
        return problem(HttpStatus.BAD_GATEWAY, "Payment provider unavailable",
                "The payment could not be started; nothing was charged. Try again in a moment.");
    }

    @ExceptionHandler(AuthenticationRequiredException.class)
    public ProblemDetail handleUnauthenticated(AuthenticationRequiredException ex) {
        return problem(HttpStatus.UNAUTHORIZED, "Authentication required", ex.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    public ProblemDetail handleForbidden(ForbiddenException ex) {
        return problem(HttpStatus.FORBIDDEN, "Access denied", ex.getMessage());
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ProblemDetail handleDuplicate(DuplicateResourceException ex) {
        return problem(HttpStatus.CONFLICT, "Duplicate resource", ex.getMessage());
    }

    /** Keycloak failed while managing accounts (SCRUM-48); its answer is logged, not sent to the client. */
    @ExceptionHandler(IdentityProviderException.class)
    public ProblemDetail handleIdentityProvider(IdentityProviderException ex) {
        LOG.error("Identity provider error: {}", ex.getMessage(), ex.getCause());
        return problem(HttpStatus.BAD_GATEWAY, "Identity provider unavailable",
                "The accounts server could not complete the request. Try again later.");
    }

    /** A database constraint (e.g. a unique email) rejected the change. SQL details are not exposed. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataConflict(DataIntegrityViolationException ex) {
        LOG.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, "Data conflict", "The request conflicts with existing data.");
    }

    /** No valid login reached the code (normally the security filter already answers 401). */
    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleNotAuthenticated(AuthenticationException ex) {
        return problem(HttpStatus.UNAUTHORIZED, "Not authenticated", "Log in to do this.");
    }

    /** The user is logged in but their role may not do this (e.g. a {@code @PreAuthorize} check failed). */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "Access denied", "You do not have permission to do this.");
    }

    /** Any other error: logged in full, but the client only gets a generic message. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        LOG.error("Unexpected error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", "An unexpected error occurred.");
    }

    /** Bean Validation errors on a {@code @Valid} request body, with one message per invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Invalid request", "One or more fields are invalid.");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    /**
     * A body that is not valid JSON keeps the standard 400. A field whose value has the wrong type or is outside a
     * fixed list (e.g. a licence category the platform does not have) is a 400 that names the field, like a Bean
     * Validation error; for a list, the message gives the accepted values. The value sent is not echoed back.
     */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Optional<InvalidFormatException> invalid = invalidFormat(ex);
        String field = invalid.map(GlobalExceptionHandler::fieldName).orElse("");
        if (invalid.isEmpty() || field.isEmpty()) {
            return super.handleHttpMessageNotReadable(ex, headers, status, request);
        }
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Invalid request", "One or more fields are invalid.");
        body.setProperty("errors", Map.of(field, invalidValueMessage(invalid.get().getTargetType())));
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    private static Optional<InvalidFormatException> invalidFormat(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof InvalidFormatException invalid) {
                return Optional.of(invalid);
            }
        }
        return Optional.empty();
    }

    /** "licenceCategory", or "stops.name" for a nested field; empty when the value is not in a named field. */
    private static String fieldName(InvalidFormatException ex) {
        return ex.getPath().stream()
                .map(JacksonException.Reference::getPropertyName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("."));
    }

    private static String invalidValueMessage(Class<?> targetType) {
        if (targetType != null && targetType.isEnum()) {
            return Arrays.stream(targetType.getEnumConstants())
                    .map(value -> ((Enum<?>) value).name())
                    .collect(Collectors.joining(", ", "must be one of: ", ""));
        }
        return "has an invalid value";
    }

    /**
     * Constraints on request parameters (e.g. a maximum length on a query parameter), with one message per invalid
     * parameter; the detail names them, e.g. "departurePoint: size must be between 0 and 255".
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            String parameter = result.getMethodParameter().getParameterName();
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                errors.putIfAbsent(parameter, error.getDefaultMessage());
            }
        }
        String detail = errors.entrySet().stream()
                .map(error -> error.getKey() + ": " + error.getValue())
                .collect(Collectors.joining("; "));
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Invalid request", detail);
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** A path that matches no endpoint, e.g. {@code GET /api/v1/unknown}; the request path is not echoed back. */
    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(
            NoResourceFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return unknownEndpoint(ex, headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleNoHandlerFoundException(
            NoHandlerFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return unknownEndpoint(ex, headers, request);
    }

    private ResponseEntity<Object> unknownEndpoint(Exception ex, HttpHeaders headers, WebRequest request) {
        ProblemDetail body = problem(HttpStatus.NOT_FOUND, "Endpoint not found",
                "There is no endpoint at this address.");
        return handleExceptionInternal(ex, body, headers, HttpStatus.NOT_FOUND, request);
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
