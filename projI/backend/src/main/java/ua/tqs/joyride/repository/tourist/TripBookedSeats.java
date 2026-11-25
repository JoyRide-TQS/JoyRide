package ua.tqs.joyride.repository.tourist;

import java.util.UUID;

/** The seats booked on a trip (the operator's dashboard, SCRUM-69). */
public record TripBookedSeats(UUID tripId, Long seats) {
}
