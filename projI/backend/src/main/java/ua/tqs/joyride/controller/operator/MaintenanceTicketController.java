package ua.tqs.joyride.controller.operator;

import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import ua.tqs.joyride.dto.operator.MaintenanceTicketRequest;
import ua.tqs.joyride.dto.operator.MaintenanceTicketResponse;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.service.operator.MaintenanceTicketService;

@RestController
@RequestMapping("/api/v1/maintenance-tickets")
@Tag(name = "Maintenance tickets", description = "Open maintenance tickets with an SLA deadline for the vehicles of "
        + "the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the vehicle belongs to another company (BR3)",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class MaintenanceTicketController {

    private final MaintenanceTicketService ticketService;

    public MaintenanceTicketController(MaintenanceTicketService ticketService) {
        this.ticketService = ticketService;
    }

    @GetMapping
    @Operation(summary = "List the tickets of the operator's company, the earliest SLA deadline first")
    @ApiResponse(responseCode = "200", description = "The tickets; overdue marks those past their deadline")
    @ApiResponse(responseCode = "400", description = "A state the platform does not have")
    public List<MaintenanceTicketResponse> listTickets(
            @Parameter(description = "Only tickets in these states; by default the open ones (OPEN, ASSIGNED and "
                    + "IN_PROGRESS)")
            @RequestParam(name = "state", required = false) Set<MaintenanceTicketState> states) {
        return ticketService.list(states);
    }

    @PostMapping
    @Operation(summary = "Open a maintenance ticket for a vehicle; the vehicle goes UNDER_MAINTENANCE and leaves its "
            + "scheduled trips")
    @ApiResponse(responseCode = "201", description = "The ticket was opened, with its SLA deadline (BR29)")
    @ApiResponse(responseCode = "400", description = "Missing or invalid fields, e.g. no title or no priority; "
            + "errors names each field")
    @ApiResponse(responseCode = "404", description = "No vehicle with this id")
    @ApiResponse(responseCode = "422", description = "The vehicle is in use, inactive or retired (BR5)")
    public ResponseEntity<MaintenanceTicketResponse> openTicket(@Valid @RequestBody MaintenanceTicketRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.open(request));
    }
}
