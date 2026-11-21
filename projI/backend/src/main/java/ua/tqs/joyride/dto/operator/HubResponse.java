package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.operator.Hub;

/**
 * A hub of the operator's company, as returned by the API.
 */
public record HubResponse(
        UUID id,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer maxVehicles,
        @Schema(type = "string", pattern = "HH:mm", example = "09:00")
        @JsonFormat(pattern = "HH:mm") LocalTime openingHours,
        @Schema(type = "string", pattern = "HH:mm", example = "19:00")
        @JsonFormat(pattern = "HH:mm") LocalTime closingHours) {

    public static HubResponse from(Hub hub) {
        return new HubResponse(hub.getId(), hub.getName(), hub.getAddress(), hub.getLatitude(),
                hub.getLongitude(), hub.getMaxVehicles(), hub.getOpeningHours(), hub.getClosingHours());
    }
}
