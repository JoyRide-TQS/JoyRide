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

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripTimesRequest;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.operator.TripTimesService;

/**
 * Correcting the actual start and end of a trip of the operator's company (SCRUM-57): the start of a trip in progress
 * (AC3), the start, the end or both of a trip completed less than 24 hours ago (AC4); never a time in the future (AC5),
 * never after the correction period (AC6), never on a scheduled or cancelled trip (AC7), never another company's trip
 * (AC8, BR3). The tourists who booked are told of the new times (agreed with the PO). "Now" is 2026-12-03 09:00 UTC;
 * the trip was scheduled on 2026-12-02 from 16:00 to 17:30 and ran from 16:05 to 17:35.
 */
@ExtendWith(MockitoExtension.class)
class TripTimesServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-03T09:00:00Z");
    private static final Instant SCHEDULED_START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant STARTED = Instant.parse("2026-12-02T16:05:00Z");
    private static final Instant ENDED = Instant.parse("2026-12-02T17:35:00Z");
    private static final List<BookingState> BOOKED = List.of(BookingState.CONFIRMED, BookingState.COMPLETED);

    @Mock
    private TripRepository trips;

    @Mock
    private BookingRepository bookings;

    @Mock
    private NotificationService notifications;

    @Mock
    private CurrentUserProvider currentUser;

    private TripTimesService service;

    private Company myCompany;
    private Trip trip;

    @BeforeEach
    void setUp() {
        service = new TripTimesService(trips, bookings, notifications, currentUser,
                Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
        myCompany = withId(new Company());
        trip = trip(myCompany);
        lenient().when(trips.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
    }

    /** The trip is locked while it is corrected, so two corrections, or a correction and the end, can't interleave. */
    @Test
    void locksTheTrip() {
        loggedInAsOperatorOf(myCompany);
        trip.getStatus().setStatus(TripState.IN_PROGRESS);
        trip.setActualStart(STARTED);

        service.correctTimes(trip.getId(), new TripTimesRequest(Instant.parse("2026-12-02T16:02:00Z"), null));

        verify(trips).findByIdForUpdate(trip.getId());
        verify(trips, never()).findById(any());
    }

    /** AC3: the start of a trip in progress; it stays IN_PROGRESS. */
    @Nested
    class TripInProgress {

        @BeforeEach
        void inProgress() {
            trip.getStatus().setStatus(TripState.IN_PROGRESS);
            trip.setActualStart(STARTED);
        }

        @Test
        void savesTheNewStartAndStaysInProgress() {
            loggedInAsOperatorOf(myCompany);
            Instant corrected = Instant.parse("2026-12-02T16:02:00Z");

            CompanyTripResponse response = service.correctTimes(trip.getId(), new TripTimesRequest(corrected, null));

            assertThat(trip.getActualStart()).isEqualTo(corrected);
            assertThat(trip.getActualEnd()).isNull();
            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.IN_PROGRESS);
            assertThat(response.actualStart()).isEqualTo(corrected);
            assertThat(response.state()).isEqualTo(TripState.IN_PROGRESS);
        }

        @Test
        void acceptsTheCurrentTime() {
            loggedInAsOperatorOf(myCompany);

            service.correctTimes(trip.getId(), new TripTimesRequest(NOW, null));

            assertThat(trip.getActualStart()).isEqualTo(NOW);
        }

        @Test
        void refusesAnEndBecauseTheTripHasNotEnded() { // agreed with the PO: end the trip instead
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(), new TripTimesRequest(null, NOW)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("in progress");
            assertTimesUnchanged(STARTED, null);
        }

        @Test
        void refusesAStartInTheFuture() { // AC5
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(NOW.plusSeconds(1), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cannot be in the future");
            assertTimesUnchanged(STARTED, null);
        }

        @Test
        void refusesAStartBeforeTheScheduledStart() { // agreed with the PO
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(SCHEDULED_START.minusSeconds(1), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("before the scheduled start");
            assertTimesUnchanged(STARTED, null);
        }
    }

    /** AC4: the start, the end or both of a trip completed less than 24 hours ago; it stays COMPLETED. */
    @Nested
    class CompletedTrip {

        @BeforeEach
        void completed() {
            trip.getStatus().setStatus(TripState.COMPLETED);
            trip.setActualStart(STARTED);
            trip.setActualEnd(ENDED);
        }

        @Test
        void savesANewStart() {
            loggedInAsOperatorOf(myCompany);
            Instant corrected = Instant.parse("2026-12-02T16:10:00Z");

            service.correctTimes(trip.getId(), new TripTimesRequest(corrected, null));

            assertTimesAre(corrected, ENDED);
        }

        @Test
        void savesANewEnd() {
            loggedInAsOperatorOf(myCompany);
            Instant corrected = Instant.parse("2026-12-02T17:50:00Z");

            service.correctTimes(trip.getId(), new TripTimesRequest(null, corrected));

            assertTimesAre(STARTED, corrected);
        }

        @Test
        void savesBoth() {
            loggedInAsOperatorOf(myCompany);
            Instant start = Instant.parse("2026-12-02T16:10:00Z");
            Instant end = Instant.parse("2026-12-02T17:50:00Z");

            CompanyTripResponse response = service.correctTimes(trip.getId(), new TripTimesRequest(start, end));

            assertTimesAre(start, end);
            assertThat(response.actualStart()).isEqualTo(start);
            assertThat(response.actualEnd()).isEqualTo(end);
            assertThat(response.state()).isEqualTo(TripState.COMPLETED);
        }

        @Test
        void acceptsACorrectionOneSecondBeforeTheCorrectionPeriodEnds() {
            TripTimesService later = serviceAt(ENDED.plus(Duration.ofHours(24)).minusSeconds(1));
            loggedInAsOperatorOf(myCompany);
            Instant corrected = Instant.parse("2026-12-02T16:10:00Z");

            later.correctTimes(trip.getId(), new TripTimesRequest(corrected, null));

            assertTimesAre(corrected, ENDED);
        }

        @Test
        void refusesAStartInTheFuture() { // AC5
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(NOW.plusSeconds(1), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cannot be in the future");
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesAnEndInTheFuture() { // AC5
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(null, NOW.plusSeconds(1))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cannot be in the future");
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesBothWhenOnlyTheEndIsInTheFuture() { // AC5: nothing is saved
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(Instant.parse("2026-12-02T16:10:00Z"), NOW.plusSeconds(60))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cannot be in the future");
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesANewStartAfterTheRecordedEnd() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(ENDED.plusSeconds(60), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("after the actual start");
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesANewEndBeforeTheRecordedStart() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(null, STARTED.minusSeconds(60))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("after the actual start");
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesAStartBeforeTheScheduledStart() { // agreed with the PO
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(SCHEDULED_START.minusSeconds(1), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("before the scheduled start");
            assertTimesUnchanged(STARTED, ENDED);
        }

        /** A completed trip that got there some other way (e.g. a data fix) may have no end or start recorded. */
        @Test
        void refusesATripWithoutAnActualEndRecorded() {
            loggedInAsOperatorOf(myCompany);
            trip.setActualEnd(null);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(), new TripTimesRequest(null, ENDED)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The trip has no actual end recorded, so its times can't be corrected.");
            assertTimesUnchanged(STARTED, null);
        }

        @Test
        void refusesAnEndWhenTheTripHasNoActualStartRecorded() {
            loggedInAsOperatorOf(myCompany);
            trip.setActualStart(null);
            Instant correctedEnd = Instant.parse("2026-12-02T17:40:00Z");

            assertThatThrownBy(() -> service.correctTimes(trip.getId(), new TripTimesRequest(null, correctedEnd)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The trip has no actual start recorded: give its actual start first.");
            assertTimesUnchanged(null, ENDED);
        }

        @Test
        void acceptsTheMissingStartWithTheEnd() {
            loggedInAsOperatorOf(myCompany);
            trip.setActualStart(null);

            service.correctTimes(trip.getId(), new TripTimesRequest(STARTED, ENDED));

            assertTimesAre(STARTED, ENDED);
        }

        @Test
        void refusesACorrectionExactlyTwentyFourHoursAfterTheEnd() { // AC6: "less than 24 hours ago"
            TripTimesService later = serviceAt(ENDED.plus(Duration.ofHours(24)));
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> later.correctTimes(trip.getId(),
                    new TripTimesRequest(Instant.parse("2026-12-02T16:10:00Z"), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("correction period has ended");
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesACorrectionMoreThanTwentyFourHoursAfterTheEnd() { // AC6
            TripTimesService later = serviceAt(ENDED.plus(Duration.ofHours(25)));
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> later.correctTimes(trip.getId(),
                    new TripTimesRequest(null, Instant.parse("2026-12-02T17:50:00Z"))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("correction period has ended");
            assertTimesUnchanged(STARTED, ENDED);
        }
    }

    /** Agreed with the PO: the tourists who booked the trip are told of the corrected times. */
    @Nested
    class Notifications {

        @BeforeEach
        void completed() {
            trip.getStatus().setStatus(TripState.COMPLETED);
            trip.setActualStart(STARTED);
            trip.setActualEnd(ENDED);
        }

        @Test
        void tellsEveryTouristWhoBookedTheTrip() {
            loggedInAsOperatorOf(myCompany);
            Booking completed = booking(BookingState.COMPLETED);
            Booking confirmed = booking(BookingState.CONFIRMED);
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), BOOKED))
                    .thenReturn(List.of(completed, confirmed));

            service.correctTimes(trip.getId(), new TripTimesRequest(Instant.parse("2026-12-02T16:10:00Z"), null));

            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
            verify(notifications).notifyTourist(eq(completed), eq(NotificationType.TRIP_TIMES_CORRECTED),
                    message.capture());
            verify(notifications).notifyTourist(eq(confirmed), eq(NotificationType.TRIP_TIMES_CORRECTED), anyString());
            assertThat(message.getValue()).contains("Ria at sunset", "corrected", "16:10", "17:35");
        }

        @Test
        void tellsNobodyWhenTheTimesDoNotChange() {
            loggedInAsOperatorOf(myCompany);

            service.correctTimes(trip.getId(), new TripTimesRequest(STARTED, ENDED));

            assertTimesAre(STARTED, ENDED);
            verify(notifications, never()).notifyTourist(any(), any(), anyString());
        }

        @Test
        void tellsNobodyWhenTheCorrectionIsRefused() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(NOW.plusSeconds(1), null))).isInstanceOf(BusinessRuleException.class);

            verify(notifications, never()).notifyTourist(any(), any(), anyString());
        }
    }

    /** AC7, AC8: which trips can be corrected. */
    @Nested
    class WhichTrips {

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = {"SCHEDULED", "CANCELLED"})
        void refusesAScheduledOrCancelledTrip(TripState state) { // AC7
            loggedInAsOperatorOf(myCompany);
            trip.getStatus().setStatus(state);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(Instant.parse("2026-12-02T16:05:00Z"), null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("in progress or completed");
            assertThat(trip.getStatus().getStatus()).isEqualTo(state);
            assertTimesUnchanged(null, null);
        }

        @Test
        void refusesARequestWithoutAnyTime() {
            trip.getStatus().setStatus(TripState.COMPLETED);
            trip.setActualStart(STARTED);
            trip.setActualEnd(ENDED);
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.correctTimes(trip.getId(), new TripTimesRequest(null, null)))
                    .isInstanceOf(BusinessRuleException.class);
            assertTimesUnchanged(STARTED, ENDED);
        }

        @Test
        void refusesATripOfAnotherCompany() { // AC8, BR3
            trip.getStatus().setStatus(TripState.IN_PROGRESS);
            trip.setActualStart(STARTED);
            loggedInAsOperatorOf(withId(new Company()));

            assertThatThrownBy(() -> service.correctTimes(trip.getId(),
                    new TripTimesRequest(Instant.parse("2026-12-02T16:02:00Z"), null)))
                    .isInstanceOf(ForbiddenException.class);
            assertTimesUnchanged(STARTED, null);
        }

        @Test
        void refusesATripThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(trips.findByIdForUpdate(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.correctTimes(missing, new TripTimesRequest(STARTED, null)))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.correctTimes(trip.getId(), new TripTimesRequest(STARTED, null)))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    /** The service with "now" at another instant, e.g. at the edge of the correction period. */
    private TripTimesService serviceAt(Instant now) {
        return new TripTimesService(trips, bookings, notifications, currentUser,
                Clock.fixed(now, ClockConfig.PLATFORM_ZONE));
    }

    private void assertTimesAre(Instant start, Instant end) {
        assertThat(trip.getActualStart()).isEqualTo(start);
        assertThat(trip.getActualEnd()).isEqualTo(end);
        assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.COMPLETED);
    }

    private void assertTimesUnchanged(Instant start, Instant end) {
        assertThat(trip.getActualStart()).isEqualTo(start);
        assertThat(trip.getActualEnd()).isEqualTo(end);
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    private Booking booking(BookingState state) {
        Tourist tourist = new Tourist();
        tourist.setUser(withId(new User()));
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setTourist(tourist);
        booking.setSeats(2);
        booking.setPrice(new BigDecimal("30.00"));
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        booking.setStatus(status);
        return booking;
    }

    private static Trip trip(Company company) {
        Hub hub = withId(new Hub());
        hub.setName("Aveiro Hub");
        hub.setCompany(company);
        TripStatus status = new TripStatus();
        status.setStatus(TripState.SCHEDULED);
        Trip trip = withId(new Trip());
        trip.setTitle("Ria at sunset");
        trip.setCompany(company);
        trip.setHub(hub);
        trip.setScheduledStart(SCHEDULED_START);
        trip.setScheduledEnd(Instant.parse("2026-12-02T17:30:00Z"));
        trip.setCapacity(20);
        trip.setPrice(new BigDecimal("15.00"));
        trip.setStatus(status);
        return trip;
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
