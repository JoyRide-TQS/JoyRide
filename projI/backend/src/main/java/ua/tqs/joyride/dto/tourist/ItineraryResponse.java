package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.ItineraryState;

/**
 * A tourist's itinerary (SCRUM-60).
 *
 * @param seats      seats of the group, the same on every trip
 * @param totalPrice price of every trip times the seats
 * @param bookable   a draft with at least one trip, all of them available
 * @param trips      in chronological order
 */
public record ItineraryResponse(
        UUID id,
        ItineraryState status,
        int seats,
        BigDecimal totalPrice,
        boolean bookable,
        List<ItineraryTripResponse> trips) {
}
