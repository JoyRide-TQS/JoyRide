package ua.tqs.joyride.service.tourist;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * The tourist dashboard's rules (SCRUM-68), with no state: which paid bookings are listed and where, and what the
 * tourist can cancel from it (SCRUM-61 rules, BR16).
 */
public final class DashboardRules {

    /** Where a listed booking goes: trips the tourist will take, or took. */
    public enum Section {
        ACTIVE,
        PAST
    }

    private DashboardRules() {
    }

    /**
     * Whether the tourist sees where the booking's vehicle is (SCRUM-429): only a paid booking, only while its trip is
     * in progress, and only once the vehicle reported a position. Before and after the trip, the vehicle's position
     * is the company's business.
     */
    public static boolean showsVehicle(Booking booking) {
        Trip trip = booking.getTrip();
        Vehicle vehicle = trip.getVehicle();
        return booking.getStatus().getStatus() == BookingState.CONFIRMED
                && trip.getStatus() != null && trip.getStatus().getStatus() == TripState.IN_PROGRESS
                && vehicle != null && vehicle.getLatitude() != null && vehicle.getLongitude() != null;
    }

    /** CONFIRMED is active, COMPLETED is past; the others (unpaid, expired, cancelled) are not listed. */
    public static Optional<Section> section(BookingState state) {
        return switch (state) {
            case CONFIRMED -> Optional.of(Section.ACTIVE);
            case COMPLETED -> Optional.of(Section.PAST);
            case PENDING_PAYMENT, EXPIRED, CANCELLED -> Optional.empty();
        };
    }

    /** A paid booking whose trip has not started (an unpaid one is removed from the cart instead). */
    public static boolean isCancellable(Booking booking, Instant now) {
        return booking.getStatus().getStatus() == BookingState.CONFIRMED
                && now.isBefore(booking.getTrip().getScheduledStart());
    }

    /** BR16: what cancelling the booking now gives back (100, 50 or 0); null when it cannot be cancelled. */
    public static Integer refundPercentNow(Booking booking, Instant now) {
        if (!isCancellable(booking, now)) {
            return null;
        }
        return RefundPolicy.percentFor(booking.getTrip().getScheduledStart(), now,
                booking.getRescheduledAt() != null);
    }

    /**
     * Whether the whole itinerary can be cancelled now, as {@code CancellationService.cancelItinerary} allows: it is
     * booked, none of its trips started or is over, and it has a trip left to cancel.
     */
    public static boolean isItineraryCancellable(Itinerary itinerary, Collection<Booking> itsBookings, Instant now) {
        return itinerary.getStatus() == ItineraryState.BOOKED
                && itsBookings.stream().noneMatch(booking -> CancellationService.isUnderWay(booking, now))
                && itsBookings.stream().anyMatch(booking -> CancellationService.isActive(booking, now));
    }
}
