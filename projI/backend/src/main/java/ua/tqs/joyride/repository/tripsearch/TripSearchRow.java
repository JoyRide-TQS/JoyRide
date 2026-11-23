package ua.tqs.joyride.repository.tripsearch;

import ua.tqs.joyride.entity.Trip;

/**
 * A trip found by {@link TripSearchQueries#searchAvailable}, with the seats held by its bookings: paid ones, and unpaid
 * ones still within their 15 minutes to pay (BR15).
 */
public record TripSearchRow(Trip trip, long bookedSeats) {
}
