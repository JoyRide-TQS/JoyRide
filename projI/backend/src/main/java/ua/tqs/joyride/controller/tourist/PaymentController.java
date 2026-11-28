package ua.tqs.joyride.controller.tourist;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.tourist.CartPaymentRequest;
import ua.tqs.joyride.dto.tourist.PaymentDetailsResponse;
import ua.tqs.joyride.dto.tourist.PaymentRequest;
import ua.tqs.joyride.dto.tourist.PaymentResponse;
import ua.tqs.joyride.service.payment.PaymentService;

/**
 * Online payments of bookings and itineraries (SCRUM-62), by the logged-in tourist. Starting a payment does not
 * confirm anything: Stripe reports the result through its webhook (BR24).
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Payments", description = "Online payments of bookings and itineraries")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not a tourist",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "400", description = "Missing payment method (or bookings, for the cart)",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "422", description = "Cannot be paid (e.g. EXPIRED, BR15); the detail says why",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "502", description = "The payment provider did not answer; nothing was charged",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping("/payments/{id}")
    @Operation(summary = "One of my payments",
            description = "Its state and the bookings it pays. PENDING until Stripe reports the result: SUCCEEDED "
                    + "(the bookings are CONFIRMED, each with its code), FAILED (the card was declined; it can be "
                    + "tried again) or REFUNDED (it arrived after the 15 minutes to pay, BR15). The payment page asks "
                    + "for it until Stripe's report arrives.")
    @ApiResponse(responseCode = "200", description = "The payment")
    @ApiResponse(responseCode = "404", description = "No such payment among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public PaymentDetailsResponse getPayment(@PathVariable UUID id) {
        return paymentService.getPayment(id);
    }

    @PostMapping("/payments")
    @Operation(summary = "Pay my cart online, in one payment",
            description = "One payment for these bookings of the tourist: single trips and whole itineraries (an "
                    + "itinerary is paid with all its trips, BR25), each PENDING_PAYMENT and within its 15 minutes to "
                    + "pay (BR15). The web UI completes it with Stripe using clientSecret; once Stripe confirms it, "
                    + "every booking is CONFIRMED and the amount is split by company. Asked again for the same "
                    + "bookings while the payment waits for Stripe, it answers the same payment.")
    @ApiResponse(responseCode = "201", description = "The payment, waiting for Stripe")
    @ApiResponse(responseCode = "404", description = "A booking is not among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<PaymentResponse> payCart(@Valid @RequestBody CartPaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.payBookings(request.bookingIds(), request.method()));
    }

    @PostMapping("/bookings/{id}/payments")
    @Operation(summary = "Pay my booking online",
            description = "Starts the payment of a PENDING_PAYMENT booking within its 15 minutes to pay (BR15), with "
                    + "an online method (CARD or MB_WAY). The web UI completes it with Stripe using clientSecret. "
                    + "Asked again while the payment waits for Stripe, it answers the same payment.")
    @ApiResponse(responseCode = "201", description = "The payment, waiting for Stripe")
    @ApiResponse(responseCode = "404", description = "No such booking among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<PaymentResponse> payBooking(@PathVariable UUID id,
            @Valid @RequestBody PaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.payBooking(id, request));
    }

    @PostMapping("/itineraries/{id}/payments")
    @Operation(summary = "Pay my itinerary online, in one step",
            description = "One payment for every booking of a BOOKED itinerary (BR25), split by company once Stripe "
                    + "confirms it. Refused when any of its bookings is no longer waiting for payment.")
    @ApiResponse(responseCode = "201", description = "The payment, waiting for Stripe")
    @ApiResponse(responseCode = "404", description = "No such itinerary among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<PaymentResponse> payItinerary(@PathVariable UUID id,
            @Valid @RequestBody PaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.payItinerary(id, request));
    }
}
