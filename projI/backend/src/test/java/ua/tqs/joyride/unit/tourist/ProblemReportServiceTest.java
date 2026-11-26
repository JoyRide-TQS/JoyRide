package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.ProblemReportRequest;
import ua.tqs.joyride.dto.tourist.ProblemReportResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.entity.tourist.ProblemReport;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.tourist.ProblemReportService;

/**
 * Reporting a problem with a vehicle (SCRUM-65, BR28), with the repositories mocked: only the tourist of a COMPLETED
 * booking, as many times as they want and with no time limit. The vehicle is the trip's; a report never changes it.
 */
@ExtendWith(MockitoExtension.class)
class ProblemReportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final UUID TOURIST_ID = UUID.randomUUID();
    private static final ProblemReportRequest REQUEST = new ProblemReportRequest("The left door does not close");

    @Mock
    private ProblemReportRepository reports;

    @Mock
    private BookingRepository bookings;

    @Mock
    private CurrentUserProvider currentUser;

    private ProblemReportService service;

    @BeforeEach
    void setUp() {
        lenient().when(currentUser.currentUser()).thenReturn(new CurrentUser(TOURIST_ID, null, Set.of(Role.TOURIST)));
        lenient().when(reports.save(any(ProblemReport.class))).thenAnswer(call -> {
            ProblemReport saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            return saved;
        });
        service = new ProblemReportService(reports, bookings, currentUser,
                Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
    }

    /** AC1. */
    @Test
    void savesTheReportLinkedToTheBookingAndItsTripsVehicle() {
        Booking booking = booking(TOURIST_ID, BookingState.COMPLETED);

        ProblemReportResponse response = service.report(booking.getId(),
                new ProblemReportRequest("  The left door does not close \n"));

        ProblemReport saved = savedReport();
        assertThat(saved.getBooking()).isSameAs(booking);
        assertThat(saved.getVehicle()).isSameAs(booking.getTrip().getVehicle());
        assertThat(saved.getDescription()).isEqualTo("The left door does not close");
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
        assertThat(response).isEqualTo(new ProblemReportResponse(saved.getId(), booking.getId(),
                booking.getTrip().getVehicle().getId(), "The left door does not close", NOW));
    }

    @Test
    void theVehicleKeepsItsState() {
        Booking booking = booking(TOURIST_ID, BookingState.COMPLETED);

        service.report(booking.getId(), REQUEST);

        assertThat(booking.getTrip().getVehicle().getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void aBookingCanHaveSeveralReports() {
        Booking booking = booking(TOURIST_ID, BookingState.COMPLETED);

        service.report(booking.getId(), REQUEST);
        service.report(booking.getId(), REQUEST);

        verify(reports, times(2)).save(any());
    }

    @Test
    void thereIsNoTimeLimitAfterTheTrip() {
        Booking booking = booking(TOURIST_ID, BookingState.COMPLETED);
        booking.getTrip().setScheduledEnd(NOW.minus(Duration.ofDays(365)));
        booking.getTrip().setActualEnd(NOW.minus(Duration.ofDays(365)));

        service.report(booking.getId(), REQUEST);

        assertThat(savedReport().getCreatedAt()).isEqualTo(NOW);
    }

    /** So nobody reports before or during the trip, nor a trip they did not take. */
    @ParameterizedTest
    @EnumSource(value = BookingState.class, mode = EnumSource.Mode.EXCLUDE, names = "COMPLETED")
    void aBookingThatIsNotCompletedIsRefused(BookingState state) {
        Booking booking = booking(TOURIST_ID, state);
        UUID id = booking.getId();

        assertThatThrownBy(() -> service.report(id, REQUEST))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining(state.name());
        verify(reports, never()).save(any());
    }

    /** AC2: whatever the booking's state, which another tourist must not learn. */
    @ParameterizedTest
    @EnumSource(BookingState.class)
    void aBookingOfAnotherTouristIsForbidden(BookingState state) {
        UUID id = booking(UUID.randomUUID(), state).getId();

        assertThatThrownBy(() -> service.report(id, REQUEST)).isInstanceOf(ForbiddenException.class);
        verify(reports, never()).save(any());
    }

    /** The database allows a booking with no tourist: it is nobody's. */
    @Test
    void aBookingWithoutATouristIsForbidden() {
        Booking booking = booking(TOURIST_ID, BookingState.COMPLETED);
        booking.setTourist(null);
        UUID id = booking.getId();

        assertThatThrownBy(() -> service.report(id, REQUEST)).isInstanceOf(ForbiddenException.class);
        verify(reports, never()).save(any());
    }

    @Test
    void anUnknownBookingIsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(bookings.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.report(unknown, REQUEST)).isInstanceOf(ResourceNotFoundException.class);
        verify(reports, never()).save(any());
    }

    @Test
    void aTripWithoutAVehicleIsRefused() {
        Booking booking = booking(TOURIST_ID, BookingState.COMPLETED);
        booking.getTrip().setVehicle(null);
        UUID id = booking.getId();

        assertThatThrownBy(() -> service.report(id, REQUEST)).isInstanceOf(BusinessRuleException.class);
        verify(reports, never()).save(any());
    }

    // ----- Helpers -----

    private ProblemReport savedReport() {
        ArgumentCaptor<ProblemReport> saved = ArgumentCaptor.forClass(ProblemReport.class);
        verify(reports).save(saved.capture());
        return saved.getValue();
    }

    /** A booking of this tourist in this state, of a trip with an AVAILABLE vehicle. */
    private Booking booking(UUID touristId, BookingState state) {
        VehicleStatus vehicleStatus = new VehicleStatus();
        vehicleStatus.setStatus(VehicleState.AVAILABLE);
        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
        vehicle.setStatus(vehicleStatus);

        Trip trip = new Trip();
        trip.setVehicle(vehicle);

        Tourist tourist = new Tourist();
        ReflectionTestUtils.setField(tourist, "userId", touristId);

        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setTourist(tourist);
        booking.setTrip(trip);
        booking.setStatus(status);
        lenient().when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));
        return booking;
    }
}
