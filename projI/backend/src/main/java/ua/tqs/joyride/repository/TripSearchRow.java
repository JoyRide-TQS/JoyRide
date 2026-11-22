package ua.tqs.joyride.repository;

import ua.tqs.joyride.entity.Trip;

/**
 * A trip found by {@link TripRepository#searchAvailable}, with the seats taken by its active bookings
 * (pending payment or confirmed).
 */
public record TripSearchRow(Trip trip, long bookedSeats) {
}
