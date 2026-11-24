package ua.tqs.joyride.service.tourist;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

import ua.tqs.joyride.entity.Itinerary;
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

    /** CONFIRMED is active, COMPLETED is past; the others (unpaid, expired, cancelled) are not listed. */
    public static Optional<Section> section(BookingState state) {
        throw new UnsupportedOperationException("SCRUM-68: not implemented yet");
    }

    /** A paid booking whose trip has not started. */
    public static boolean isCancellable(Booking booking, Instant now) {
        throw new UnsupportedOperationException("SCRUM-68: not implemented yet");
    }

    /** BR16: what cancelling the booking now gives back (100, 50 or 0); null when it cannot be cancelled. */
    public static Integer refundPercentNow(Booking booking, Instant now) {
        throw new UnsupportedOperationException("SCRUM-68: not implemented yet");
    }

    /**
     * Whether the whole itinerary can be cancelled now, as {@code CancellationService.cancelItinerary} allows: it is
     * booked, none of its trips started or is over, and it has a trip left to cancel.
     */
    public static boolean isItineraryCancellable(Itinerary itinerary, Collection<Booking> itsBookings, Instant now) {
        throw new UnsupportedOperationException("SCRUM-68: not implemented yet");
    }
}
