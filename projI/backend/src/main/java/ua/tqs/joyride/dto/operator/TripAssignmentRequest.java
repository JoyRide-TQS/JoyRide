package ua.tqs.joyride.dto.operator;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;

/**
 * The vehicle, the driver or both to assign to a trip of the operator's company (SCRUM-56). What is left out stays as
 * it is on the trip, so one can be assigned or replaced at a time.
 */
public record TripAssignmentRequest(
        @Schema(description = "A vehicle of the company, at the trip's departure hub; leave out to keep the trip's")
        UUID vehicleId,

        @Schema(description = "A driver of the company; leave out to keep the trip's")
        UUID driverId) {

    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "give a vehicle, a driver or both")
    public boolean isVehicleOrDriverGiven() {
        return vehicleId != null || driverId != null;
    }
}
