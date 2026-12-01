package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;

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

    public static ItineraryResponse from(Itinerary itinerary, List<ItineraryTripResponse> trips) {
        BigDecimal pricePerPerson = itinerary.getTrips().stream()
                .map(Trip::getPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean bookable = itinerary.getStatus() == ItineraryState.DRAFT && !trips.isEmpty()
                && trips.stream().allMatch(trip -> trip.availability() == TripAvailability.AVAILABLE);
        return new ItineraryResponse(itinerary.getId(), itinerary.getStatus(), itinerary.getSeats(),
                pricePerPerson.multiply(BigDecimal.valueOf(itinerary.getSeats())), bookable, trips);
    }
}
