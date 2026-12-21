package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.dto.operator.RouteStopDto;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * One trip, for its booking page (SCRUM-59): what the search shows, plus what the tourist needs to book it.
 *
 * @param departurePoint    name of the hub the trip leaves from
 * @param departureAddress  address of that hub
 * @param price             price of one seat
 * @param seatsLeft         seats not held by bookings; never negative
 * @param full              no seats left
 * @param maxSeatsPerPerson most seats one person may hold on this trip (BR33)
 * @param bookable          the trip is scheduled, has not started and at least its company's booking cutoff is left
 *                          before it departs (BR12)
 * @param bookingCutoffMinutes how long before the departure its company closes the bookings (BR12, SCRUM-70)
 * @param paymentHoldMinutes   how long its company holds the seats of an unpaid booking (BR15, SCRUM-471)
 * @param route             the stops of its route, in order: the first is the departure point; none if it has no
 *                          route
 */
public record TripDetailsResponse(
        UUID id,
        String title,
        String companyName,
        VehicleCategory vehicleType,
        String departurePoint,
        String departureAddress,
        Instant startTime,
        Instant endTime,
        long durationMinutes,
        BigDecimal price,
        int seatsLeft,
        boolean full,
        int maxSeatsPerPerson,
        boolean bookable,
        long bookingCutoffMinutes,
        long paymentHoldMinutes,
        List<RouteStopDto> route) {

    public static TripDetailsResponse from(Trip trip, int seatsLeft, boolean bookable, Duration bookingCutoff,
            Duration paymentHold, List<RouteStopDto> route) {
        VehicleCategory vehicleType = trip.getVehicle().getType().getType();
        return new TripDetailsResponse(trip.getId(), trip.getTitle(), trip.getCompany().getName(), vehicleType,
                trip.getHub().getName(), trip.getHub().getAddress(), trip.getScheduledStart(), trip.getScheduledEnd(),
                trip.scheduledDurationMinutes(), trip.getPrice(), seatsLeft, seatsLeft == 0,
                vehicleType.maxSeatsPerPerson(), bookable, bookingCutoff.toMinutes(), paymentHold.toMinutes(),
                route);
    }
}
