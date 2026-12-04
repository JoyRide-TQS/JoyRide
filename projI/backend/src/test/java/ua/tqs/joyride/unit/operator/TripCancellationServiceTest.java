package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.bookingStatus;
import static ua.tqs.joyride.unit.support.TestEntities.hub;
import static ua.tqs.joyride.unit.support.TestEntities.touristWithAccount;
import static ua.tqs.joyride.unit.support.TestEntities.tripStatus;
import static ua.tqs.joyride.unit.support.TestEntities.withId;
import static ua.tqs.joyride.unit.support.TestUsers.operator;
import static ua.tqs.joyride.unit.support.TestUsers.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.unit.support.TestEntities;
import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.operator.TripCancellationService;
import ua.tqs.joyride.service.operator.VehicleReservations;
import ua.tqs.joyride.service.payment.BookingRefunds;

/**
 * Cancelling a trip of the operator's company (SCRUM-55): it becomes CANCELLED and frees its vehicle and driver
 * (AC6); its bookings are cancelled, those paid online with a full refund (AC7) and the others without (AC8), and
 * every tourist is notified. Only the trip's own bookings change, even inside an itinerary (AC9). Only scheduled trips
 * are cancelled (AC10), and only the company's own (AC11).
 */
@ExtendWith(MockitoExtension.class)
class TripCancellationServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final List<BookingState> ACTIVE = List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED);

    @Mock
    private TripRepository trips;

    @Mock
    private TripStatusRepository tripStatuses;

    @Mock
    private BookingRepository bookings;

    @Mock
    private BookingStatusRepository bookingStatuses;

    @Mock
    private BookingRefunds refunds;

    @Mock
    private NotificationService notifications;

    @Mock
    private CurrentUserProvider currentUser;

    @Mock
    private VehicleReservations reservations;

    private TripCancellationService service;

    private Company myCompany;
    private Trip trip;
    private final BookingStatus cancelledBooking = bookingStatus(BookingState.CANCELLED);

    @BeforeEach
    void setUp() {
        service = new TripCancellationService(trips, tripStatuses, bookings, bookingStatuses, refunds, notifications,
                currentUser, reservations);
        myCompany = withId(new Company());
        trip = trip(myCompany);
        lenient().when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));
        TripStatus cancelled = tripStatus(TripState.CANCELLED);
        lenient().when(tripStatuses.findByStatus(TripState.CANCELLED)).thenReturn(Optional.of(cancelled));
        lenient().when(bookingStatuses.findByStatus(BookingState.CANCELLED)).thenReturn(Optional.of(cancelledBooking));
    }

    /** AC6: the trip is CANCELLED, so tourists no longer find it, and its vehicle and driver are free again. */
    @Nested
    class CancelTheTrip {

        @Test
        void changesTheTripToCancelled() {
            loggedInAsOperatorOf(myCompany);

            CompanyTripResponse cancelled = service.cancelTrip(trip.getId());

            assertThat(cancelled.state()).isEqualTo(TripState.CANCELLED);
            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.CANCELLED);
            assertThat(cancelled.visibleToTourists()).isFalse();
        }

        @Test
        void freesItsVehicleAndDriver() {
            loggedInAsOperatorOf(myCompany);
            trip.setVehicle(withId(new Vehicle()));
            trip.setDriver(withId(new Driver()));

            CompanyTripResponse cancelled = service.cancelTrip(trip.getId());

            assertThat(trip.getVehicle()).isNull();
            assertThat(trip.getDriver()).isNull();
            assertThat(cancelled.vehicleId()).isNull();
            assertThat(cancelled.driverId()).isNull();
        }

        @Test
        void releasesItsVehicleSoItCanBeAvailableAgain() { // SCRUM-56, agreed with the PO
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = withId(new Vehicle());
            trip.setVehicle(vehicle);

            service.cancelTrip(trip.getId());

            verify(reservations).release(vehicle, trip.getId());
        }

        @Test
        void aTripWithoutAVehicleHasNothingToRelease() {
            loggedInAsOperatorOf(myCompany);

            service.cancelTrip(trip.getId());

            verify(reservations, never()).release(any(), any());
        }
    }

    /** AC7, AC8: the bookings are cancelled; those paid online are refunded in full; every tourist is notified. */
    @Nested
    class Bookings {

        @Test
        void cancelsAndRefundsTheBookingsPaidOnline() {
            loggedInAsOperatorOf(myCompany);
            Booking paidOnline = booking(BookingState.CONFIRMED);
            when(bookings.lockByTripIdAndStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(paidOnline));
            when(refunds.refundIfPaidOnline(paidOnline)).thenReturn(true);

            service.cancelTrip(trip.getId());

            assertThat(paidOnline.getStatus()).isSameAs(cancelledBooking);
            verify(refunds).refundIfPaidOnline(paidOnline);
            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
            verify(notifications).notifyTourist(eq(paidOnline), eq(NotificationType.TRIP_CANCELLED), message.capture());
            assertThat(message.getValue()).contains("Ria at sunset", "cancelled", "refund");
        }

        @Test
        void cancelsTheUnpaidAndPayInPersonBookingsWithoutARefund() {
            loggedInAsOperatorOf(myCompany);
            Booking unpaid = booking(BookingState.PENDING_PAYMENT);
            Booking payInPerson = booking(BookingState.CONFIRMED);
            when(bookings.lockByTripIdAndStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(unpaid, payInPerson));
            when(refunds.refundIfPaidOnline(any())).thenReturn(false);

            service.cancelTrip(trip.getId());

            assertThat(unpaid.getStatus()).isSameAs(cancelledBooking);
            assertThat(payInPerson.getStatus()).isSameAs(cancelledBooking);
            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
            verify(notifications).notifyTourist(eq(unpaid), eq(NotificationType.TRIP_CANCELLED), message.capture());
            verify(notifications).notifyTourist(eq(payInPerson), eq(NotificationType.TRIP_CANCELLED), anyString());
            assertThat(message.getValue()).contains("Ria at sunset", "cancelled").doesNotContain("refund");
        }

        /**
         * AC9: only the bookings of this trip are looked up and cancelled; an itinerary's bookings of other trips are
         * checked end to end in TripChangeControllerIT and the feature.
         */
        @Test
        void cancelsOnlyTheBookingsOfThisTrip() {
            loggedInAsOperatorOf(myCompany);
            Booking ofThisTrip = booking(BookingState.CONFIRMED);
            when(bookings.lockByTripIdAndStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(ofThisTrip));

            service.cancelTrip(trip.getId());

            verify(bookings).lockByTripIdAndStatusIn(trip.getId(), ACTIVE);
            assertThat(ofThisTrip.getStatus()).isSameAs(cancelledBooking);
        }

        @Test
        void aTripWithoutBookingsNotifiesNobody() {
            loggedInAsOperatorOf(myCompany);

            service.cancelTrip(trip.getId());

            verify(notifications, never()).notifyTourist(any(), any(), anyString());
            verify(refunds, never()).refundIfPaidOnline(any());
        }
    }

    /** AC10, AC11: only the company's scheduled trips are cancelled. */
    @Nested
    class WhichTripsAreCancelled {

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = {"IN_PROGRESS", "COMPLETED", "CANCELLED"})
        void refusesATripThatIsNotScheduled(TripState state) {
            loggedInAsOperatorOf(myCompany);
            trip.getStatus().setStatus(state);

            assertThatThrownBy(() -> service.cancelTrip(trip.getId()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled");
            assertThat(trip.getStatus().getStatus()).isEqualTo(state);
            verify(bookings, never()).lockByTripIdAndStatusIn(any(), any());
        }

        @Test
        void refusesATripOfAnotherCompany() {
            loggedInAsOperatorOf(withId(new Company()));

            assertThatThrownBy(() -> service.cancelTrip(trip.getId())).isInstanceOf(ForbiddenException.class);
            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.SCHEDULED);
        }

        @Test
        void refusesATripThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(trips.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.cancelTrip(missing)).isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(tourist(USER_ID));

            assertThatThrownBy(() -> service.cancelTrip(trip.getId())).isInstanceOf(ForbiddenException.class)
                    .hasMessage("Only operators can manage trips.");
        }
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(operator(USER_ID, company));
    }

    private Booking booking(BookingState state) {
        Booking booking = TestEntities.booking(trip, state, 2, "30.00");
        booking.setTourist(touristWithAccount());
        return booking;
    }

    private static Trip trip(Company company) {
        Trip trip = TestEntities.trip(company, hub(company, "Aveiro Hub"), TripState.SCHEDULED,
                Instant.parse("2026-12-02T16:00:00Z"), Instant.parse("2026-12-02T17:30:00Z"));
        trip.setCapacity(20);
        trip.setPrice(new BigDecimal("15.00"));
        return trip;
    }
}
