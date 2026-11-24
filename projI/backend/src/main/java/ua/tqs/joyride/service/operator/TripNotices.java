package ua.tqs.joyride.service.operator;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.tourist.Booking;

/**
 * The texts of the notifications tourists get when a trip they booked changes (SCRUM-55) or its times are corrected
 * (SCRUM-57), in Portuguese time.
 */
final class TripNotices {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH).withZone(ClockConfig.PLATFORM_ZONE);
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(ClockConfig.PLATFORM_ZONE);

    private TripNotices() {
    }

    /** AC4: the new schedule, and the right to cancel with a full refund. */
    static String rescheduled(Trip trip) {
        return "The trip \"%s\" was rescheduled: it now runs on %s from %s to %s (Portuguese time). If the new time "
                .formatted(trip.getTitle(), DAY.format(trip.getScheduledStart()), TIME.format(trip.getScheduledStart()),
                        TIME.format(trip.getScheduledEnd()))
                + "doesn't suit you, you can cancel your booking with a full refund.";
    }

    /** AC7, AC8: the trip and the booking are cancelled; the refund, if there is one. */
    static String cancelled(Trip trip, Booking booking, boolean refunded) {
        String text = "The trip \"%s\" on %s at %s was cancelled by its operator, so your booking was cancelled."
                .formatted(trip.getTitle(), DAY.format(trip.getScheduledStart()), time(trip.getScheduledStart()));
        if (!refunded) {
            return text;
        }
        NumberFormat euros = NumberFormat.getCurrencyInstance(Locale.of("pt", "PT"));
        return text + " You will get a full refund of " + euros.format(booking.getPrice())
                + " on the method you paid with.";
    }

    /** SCRUM-57: the operator corrected when the trip actually started or ended. */
    static String timesCorrected(Trip trip) {
        String text = "The times of the trip \"%s\" were corrected by its operator: it started on %s at %s"
                .formatted(trip.getTitle(), DAY.format(trip.getActualStart()), time(trip.getActualStart()));
        if (trip.getActualEnd() == null) {
            return text + " (Portuguese time).";
        }
        return text + " and ended at %s (Portuguese time).".formatted(time(trip.getActualEnd()));
    }

    /**
     * SCRUM-56, agreed with the PO: the trip's vehicle was taken out of service; the booking stays as it is while the
     * operator assigns another one.
     */
    static String vehicleWithdrawn(Trip trip) {
        return ("The vehicle of the trip \"%s\" on %s at %s was taken out of service. Your booking stays as it is "
                + "while the operator assigns another vehicle.")
                .formatted(trip.getTitle(), DAY.format(trip.getScheduledStart()), time(trip.getScheduledStart()));
    }

    private static String time(Instant instant) {
        return TIME.format(instant);
    }
}
