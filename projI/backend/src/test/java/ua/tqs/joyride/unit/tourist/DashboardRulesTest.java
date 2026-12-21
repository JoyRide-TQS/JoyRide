package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.tqs.joyride.unit.support.TestEntities.bookingStatus;
import static ua.tqs.joyride.unit.support.TestEntities.tripStatus;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;
import static ua.tqs.joyride.unit.support.TestEntities.withId;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.service.tourist.DashboardRules;
import ua.tqs.joyride.service.tourist.DashboardRules.Section;

/**
 * The tourist dashboard's rules (SCRUM-68): only paid trips the tourist will take (CONFIRMED, "active") or took
 * (COMPLETED, "past") are listed; a paid booking can be cancelled until its trip starts, giving back what BR16 says
 * (100% from 24h before, 50% from 2h, nothing after; in full when the operator rescheduled the trip); a booked
 * itinerary can be cancelled whole until one of its trips starts.
 */
class DashboardRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Duration IN_THREE_DAYS = Duration.ofDays(3);

    @Nested
    class WhereABookingIsListed {

        /** Every state has an answer: the switch must name them all, so a new state cannot go unclassified. */
        @ParameterizedTest
        @EnumSource(BookingState.class)
        void ofEveryState(BookingState state) {
            Optional<Section> expected = switch (state) {
                case CONFIRMED -> Optional.of(Section.ACTIVE);
                case COMPLETED -> Optional.of(Section.PAST);
                case PENDING_PAYMENT, EXPIRED, CANCELLED -> Optional.empty();
            };

            assertThat(DashboardRules.section(state)).isEqualTo(expected);
        }
    }

    @Nested
    class Cancellable {

        @Test
        void aPaidBookingBeforeItsTrip() {
            assertThat(DashboardRules.isCancellable(booking(BookingState.CONFIRMED, IN_THREE_DAYS), NOW)).isTrue();
        }

        /** The boundary: one second before the trip starts it still can be (BR16 gives nothing back, though). */
        @Test
        void aPaidBookingOneSecondBeforeItsTrip() {
            assertThat(DashboardRules.isCancellable(booking(BookingState.CONFIRMED, Duration.ofSeconds(1)), NOW))
                    .isTrue();
        }

        @Test
        void notOnceItsTripStarted() {
            assertThat(DashboardRules.isCancellable(booking(BookingState.CONFIRMED, Duration.ZERO), NOW)).isFalse();
            assertThat(DashboardRules.isCancellable(booking(BookingState.CONFIRMED, Duration.ofMinutes(-10)), NOW))
                    .isFalse();
        }

        /** Only a paid booking: an unpaid one is removed from the cart; the others are over. */
        @ParameterizedTest
        @EnumSource(value = BookingState.class, names = "CONFIRMED", mode = EnumSource.Mode.EXCLUDE)
        void notABookingInAnotherState(BookingState state) {
            assertThat(DashboardRules.isCancellable(booking(state, IN_THREE_DAYS), NOW)).isFalse();
        }
    }

    @Nested
    class RefundPercentNow {

        /** BR16, at its boundaries. */
        @ParameterizedTest(name = "{0} before the trip: {1}%")
        @CsvSource({
            "P3D, 100",
            "PT24H, 100",
            "PT23H59M59S, 50",
            "PT2H, 50",
            "PT1H59M59S, 0",
            "PT1S, 0"
        })
        void byTheTimeLeftBeforeTheTrip(Duration notice, int percent) {
            assertThat(DashboardRules.refundPercentNow(booking(BookingState.CONFIRMED, notice), NOW))
                    .isEqualTo(percent);
        }

        /** SCRUM-55 AC4: a rescheduled trip is refunded in full, whatever the time left. */
        @Test
        void inFullWhenTheOperatorRescheduledTheTrip() {
            Booking booking = booking(BookingState.CONFIRMED, Duration.ofHours(1));
            booking.setRescheduledAt(NOW.minus(Duration.ofDays(1)));

            assertThat(DashboardRules.refundPercentNow(booking, NOW)).isEqualTo(100);
        }

        @Test
        void noneWhenItCannotBeCancelled() {
            assertThat(DashboardRules.refundPercentNow(booking(BookingState.CONFIRMED, Duration.ofMinutes(-10)), NOW))
                    .isNull();
            assertThat(DashboardRules.refundPercentNow(booking(BookingState.COMPLETED, Duration.ofDays(-1)), NOW))
                    .isNull();
        }
    }

    @Nested
    class ItineraryCancellable {

        @Test
        void aBookedItineraryWhoseTripsHaveNotStarted() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);

            assertThat(DashboardRules.isItineraryCancellable(itinerary, List.of(
                    booking(BookingState.CONFIRMED, Duration.ofDays(2)),
                    booking(BookingState.CONFIRMED, Duration.ofDays(2).plusHours(2))), NOW)).isTrue();
        }

        /** Its trips still ahead are cancelled one by one (SCRUM-61). */
        @Test
        void notOnceOneOfItsTripsStarted() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);

            assertThat(DashboardRules.isItineraryCancellable(itinerary, List.of(
                    booking(BookingState.CONFIRMED, Duration.ofMinutes(-10)),
                    booking(BookingState.CONFIRMED, Duration.ofHours(3))), NOW)).isFalse();
        }

        @Test
        void notOnceOneOfItsTripsIsOver() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);

            assertThat(DashboardRules.isItineraryCancellable(itinerary, List.of(
                    booking(BookingState.COMPLETED, Duration.ofDays(-1)),
                    booking(BookingState.CONFIRMED, Duration.ofDays(1))), NOW)).isFalse();
        }

        /** The trips already cancelled do not stop it, as long as one is left to cancel. */
        @Test
        void withSomeOfItsTripsAlreadyCancelled() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);

            assertThat(DashboardRules.isItineraryCancellable(itinerary, List.of(
                    booking(BookingState.CANCELLED, Duration.ofDays(1)),
                    booking(BookingState.CONFIRMED, Duration.ofDays(2))), NOW)).isTrue();
        }

        @Test
        void notWithNoTripLeftToCancel() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);

            assertThat(DashboardRules.isItineraryCancellable(itinerary, List.of(
                    booking(BookingState.CANCELLED, Duration.ofDays(1))), NOW)).isFalse();
        }

        @ParameterizedTest
        @EnumSource(value = ItineraryState.class, names = "BOOKED", mode = EnumSource.Mode.EXCLUDE)
        void notAnItineraryThatIsNotBooked(ItineraryState state) {
            assertThat(DashboardRules.isItineraryCancellable(itinerary(state), List.of(
                    booking(BookingState.CONFIRMED, Duration.ofDays(2))), NOW)).isFalse();
        }
    }

    /** SCRUM-429: where the vehicle is, only for a paid booking while its trip is in progress. */
    @Nested
    class ShowsTheVehicle {

        @Test
        void ofAPaidBookingWhileItsTripIsInProgress() {
            assertThat(DashboardRules.showsVehicle(onTrip(BookingState.CONFIRMED, TripState.IN_PROGRESS, true)))
                    .isTrue();
        }

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
        void notBeforeOrAfterTheTrip(TripState state) {
            assertThat(DashboardRules.showsVehicle(onTrip(BookingState.CONFIRMED, state, true))).isFalse();
        }

        @ParameterizedTest
        @EnumSource(value = BookingState.class, names = "CONFIRMED", mode = EnumSource.Mode.EXCLUDE)
        void notOfABookingInAnotherState(BookingState state) {
            assertThat(DashboardRules.showsVehicle(onTrip(state, TripState.IN_PROGRESS, true))).isFalse();
        }

        @Test
        void notBeforeTheVehicleReportsAPosition() {
            assertThat(DashboardRules.showsVehicle(onTrip(BookingState.CONFIRMED, TripState.IN_PROGRESS, false)))
                    .isFalse();
        }

        @Test
        void notOfATripWithoutAVehicle() {
            Booking booking = onTrip(BookingState.CONFIRMED, TripState.IN_PROGRESS, true);
            booking.getTrip().setVehicle(null);

            assertThat(DashboardRules.showsVehicle(booking)).isFalse();
        }

        private static Booking onTrip(BookingState bookingState, TripState tripState, boolean reported) {
            Booking booking = booking(bookingState, Duration.ofMinutes(-10));
            booking.getTrip().setStatus(tripStatus(tripState));
            Vehicle vehicle = vehicle("RT-MOL-01", VehicleState.IN_USE);
            if (reported) {
                vehicle.setLatitude(new BigDecimal("40.641100"));
                vehicle.setLongitude(new BigDecimal("-8.653600"));
            }
            booking.getTrip().setVehicle(vehicle);
            return booking;
        }
    }

    // ----- Helpers -----

    /** A booking of one seat, made a day ago, on a trip leaving {@code departsIn} from now (negative: it left). */
    private static Booking booking(BookingState state, Duration departsIn) {
        Trip trip = new Trip();
        trip.setPrice(new BigDecimal("20.00"));
        trip.setScheduledStart(NOW.plus(departsIn));
        trip.setScheduledEnd(NOW.plus(departsIn).plus(Duration.ofHours(1)));
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(trip.getPrice());
        booking.setStatus(bookingStatus(state));
        booking.setCreatedAt(NOW.minus(Duration.ofDays(1)));
        return booking;
    }

    private static Itinerary itinerary(ItineraryState state) {
        Itinerary itinerary = withId(new Itinerary());
        itinerary.setStatus(state);
        return itinerary;
    }
}
