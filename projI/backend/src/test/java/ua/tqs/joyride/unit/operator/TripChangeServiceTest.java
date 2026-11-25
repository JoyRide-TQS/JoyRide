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
import java.time.LocalDate;
import java.time.LocalTime;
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
import ua.tqs.joyride.dto.operator.RouteStopDto;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.operator.TripChangeService;
import ua.tqs.joyride.service.operator.RulesOfUse;

/**
 * Changing a trip of the operator's company (SCRUM-55): its details are updated and it stays SCHEDULED (AC1), the
 * capacity never drops below the seats booked (AC2), bookings keep their price (AC3), a reschedule keeps the bookings,
 * notifies their tourists and lets them cancel with a full refund (AC4), and the assigned vehicle and driver must be
 * free at the new time (AC5). Only scheduled trips change (AC10), and only the company's own (AC11). "Now" is
 * 2026-12-01 09:00 UTC; the trip runs on 2026-12-02 from 16:00 to 17:30.
 */
@ExtendWith(MockitoExtension.class)
class TripChangeServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final List<BookingState> ACTIVE = List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED);
    private static final RouteStopDto CANAL = new RouteStopDto("Canal Central", new BigDecimal("40.641100"),
            new BigDecimal("-8.653600"));
    private static final RouteStopDto COSTA_NOVA = new RouteStopDto("Costa Nova", new BigDecimal("40.611900"),
            new BigDecimal("-8.751700"));

    @Mock
    private TripRepository trips;

    @Mock
    private HubRepository hubs;

    @Mock
    private BookingRepository bookings;

    @Mock
    private NotificationService notifications;

    @Mock
    private CurrentUserProvider currentUser;

    private TripChangeService service;

    /**
     * The company's rules of use (SCRUM-70): the defaults, but with no gap between trips, as the SCRUM-55 tests below
     * were written; {@link RulesOfUseOfTheCompany} sets the gap.
     */
    private RulesOfUse rules = withGap(Duration.ZERO);

    private Company myCompany;
    private Hub myHub;
    private Trip trip;

    @BeforeEach
    void setUp() {
        service = new TripChangeService(trips, hubs, bookings, notifications, currentUser,
                companyId -> rules, Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
        myCompany = withId(new Company());
        myHub = hub(myCompany);
        trip = trip(myCompany, myHub);
        lenient().when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));
        lenient().when(hubs.findById(myHub.getId())).thenReturn(Optional.of(myHub));
    }

    /** AC1: the new details are saved and the trip stays SCHEDULED. */
    @Nested
    class ChangeTheDetails {

        @Test
        void updatesTheRouteScheduleCapacityAndPriceAndStaysScheduled() {
            loggedInAsOperatorOf(myCompany);
            RouteStopDto lighthouse = new RouteStopDto("Barra lighthouse", new BigDecimal("40.642900"),
                    new BigDecimal("-8.747700"));
            TripRequest changes = new TripRequest("Ria at night", myHub.getId(), List.of(CANAL, lighthouse),
                    START.plus(Duration.ofHours(2)), END.plus(Duration.ofHours(3)), 25, new BigDecimal("18.50"));

            CompanyTripResponse changed = service.changeTrip(trip.getId(), changes);

            assertThat(changed.title()).isEqualTo("Ria at night");
            assertThat(changed.route()).extracting(RouteStopDto::name).containsExactly("Canal Central",
                    "Barra lighthouse");
            assertThat(changed.scheduledStart()).isEqualTo(START.plus(Duration.ofHours(2)));
            assertThat(changed.scheduledEnd()).isEqualTo(END.plus(Duration.ofHours(3)));
            assertThat(changed.durationMinutes()).isEqualTo(150);
            assertThat(changed.capacity()).isEqualTo(25);
            assertThat(changed.pricePerSeat()).isEqualByComparingTo("18.50");
            assertThat(changed.state()).isEqualTo(TripState.SCHEDULED);
            assertThat(trip.getTitle()).isEqualTo("Ria at night");
            assertThat(trip.getCapacity()).isEqualTo(25);
        }

        /** A trip already scheduled in the past (not started) can still get other changes. */
        @Test
        void keepsAnUnchangedScheduleEvenIfItsStartHasPassed() {
            loggedInAsOperatorOf(myCompany);
            trip.setScheduledStart(NOW.minus(Duration.ofMinutes(10)));
            trip.setScheduledEnd(NOW.plus(Duration.ofMinutes(50)));

            CompanyTripResponse changed = service.changeTrip(trip.getId(),
                    request(trip.getScheduledStart(), trip.getScheduledEnd(), 20, "20.00"));

            assertThat(changed.pricePerSeat()).isEqualByComparingTo("20.00");
        }

        @Test
        void refusesAnEndThatIsNotAfterTheStart() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, START, 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled end");
            assertThat(trip.getScheduledEnd()).isEqualTo(END);
        }

        @Test
        void refusesANewStartInThePast() {
            loggedInAsOperatorOf(myCompany);
            Instant past = NOW.minus(Duration.ofMinutes(1));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(),
                    request(past, past.plus(Duration.ofHours(1)), 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled start");
            assertThat(trip.getScheduledStart()).isEqualTo(START);
        }

        @Test
        void refusesAHubOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Hub theirs = hub(withId(new Company()));
            when(hubs.findById(theirs.getId())).thenReturn(Optional.of(theirs));
            TripRequest request = new TripRequest("Ria at sunset", theirs.getId(), List.of(CANAL, COSTA_NOVA), START,
                    END, 20, new BigDecimal("15.00"));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request)).isInstanceOf(ForbiddenException.class);
            assertThat(trip.getHub()).isSameAs(myHub);
        }
    }

    /** AC2: the capacity cannot drop below the seats already booked. */
    @Nested
    class Capacity {

        @Test
        void refusesACapacityBelowTheSeatsBooked() {
            loggedInAsOperatorOf(myCompany);
            when(bookings.seatsHeldOnTrip(trip.getId(), NOW)).thenReturn(10);

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, END, 8, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The capacity cannot be lower than the 10 seats already booked.");
            assertThat(trip.getCapacity()).isEqualTo(20);
        }

        @Test
        void acceptsACapacityEqualToTheSeatsBooked() {
            loggedInAsOperatorOf(myCompany);
            when(bookings.seatsHeldOnTrip(trip.getId(), NOW)).thenReturn(10);

            CompanyTripResponse changed = service.changeTrip(trip.getId(), request(START, END, 10, "15.00"));

            assertThat(changed.capacity()).isEqualTo(10);
        }
    }

    /** AC3: the bookings keep the price they were made at. */
    @Test
    void aPriceChangeLeavesTheBookingsPricesAlone() {
        loggedInAsOperatorOf(myCompany);
        Booking booking = booking(BookingState.CONFIRMED, "30.00");
        lenient().when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(booking));

        service.changeTrip(trip.getId(), request(START, END, 20, "25.00"));

        assertThat(trip.getPrice()).isEqualByComparingTo("25.00");
        assertThat(booking.getPrice()).isEqualByComparingTo("30.00");
    }

    /** AC4: a reschedule keeps the bookings, notifies their tourists and lets them cancel with a full refund. */
    @Nested
    class Reschedule {

        @Test
        void keepsTheBookingsInTheirStateAndLetsThemBeCancelledWithAFullRefund() {
            loggedInAsOperatorOf(myCompany);
            Booking confirmed = booking(BookingState.CONFIRMED, "30.00");
            Booking unpaid = booking(BookingState.PENDING_PAYMENT, "15.00");
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(confirmed, unpaid));

            service.changeTrip(trip.getId(), request(START.plus(Duration.ofHours(2)), END.plus(Duration.ofHours(2)),
                    20, "15.00"));

            assertThat(confirmed.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
            assertThat(unpaid.getStatus().getStatus()).isEqualTo(BookingState.PENDING_PAYMENT);
            assertThat(confirmed.getRescheduledAt()).isEqualTo(NOW);
            assertThat(unpaid.getRescheduledAt()).isEqualTo(NOW);
        }

        @Test
        void notifiesEachTouristOfTheNewSchedule() {
            loggedInAsOperatorOf(myCompany);
            Booking first = booking(BookingState.CONFIRMED, "30.00");
            Booking second = booking(BookingState.CONFIRMED, "15.00");
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(first, second));

            service.changeTrip(trip.getId(), request(START.plus(Duration.ofHours(2)), END.plus(Duration.ofHours(2)),
                    20, "15.00"));

            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
            verify(notifications).notifyTourist(eq(first), eq(NotificationType.TRIP_RESCHEDULED), message.capture());
            verify(notifications).notifyTourist(eq(second), eq(NotificationType.TRIP_RESCHEDULED), anyString());
            assertThat(message.getValue()).contains("Ria at sunset", "rescheduled", "full refund");
        }

        @Test
        void aChangeThatKeepsTheScheduleNotifiesNobody() {
            loggedInAsOperatorOf(myCompany);
            Booking booking = booking(BookingState.CONFIRMED, "30.00");
            lenient().when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), ACTIVE)).thenReturn(List.of(booking));

            service.changeTrip(trip.getId(), request(START, END, 22, "15.00"));

            verify(notifications, never()).notifyTourist(any(), any(), anyString());
            assertThat(booking.getRescheduledAt()).isNull();
        }
    }

    /** AC5: the assigned vehicle and driver must be free at the new time. */
    /** SCRUM-70: a new schedule meets the company's rules of use (AC8, AC9) and the turnaround gap (BR8). */
    @Nested
    class RulesOfUseOfTheCompany {

        @Test
        void refusesANewScheduleOutsideTheAllowedDuration() { // AC8
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.changeTrip(trip.getId(),
                    request(START, START.plus(Duration.ofMinutes(20)), 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("duration");
            assertThat(trip.getScheduledEnd()).isEqualTo(END);
        }

        @Test
        void refusesANewScheduleOutsideTheHubsOpeningHours() { // AC9: the hub closes at 22:00
            loggedInAsOperatorOf(myCompany);
            Instant late = Instant.parse("2026-12-02T21:30:00Z");

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(late, late.plus(Duration.ofHours(1)),
                    20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("opening hours");
        }

        @Test
        void aChangeThatKeepsTheScheduleIsNotCheckedAgainstNewRules() { // the rules apply to new schedules only
            loggedInAsOperatorOf(myCompany);
            rules = new RulesOfUse(Duration.ofHours(2), Duration.ofHours(3), Duration.ofMinutes(30),
                    Duration.ofMinutes(15), RulesOfUse.defaults().minEnergyLevel(), Duration.ZERO);

            service.changeTrip(trip.getId(), request(START, END, 20, "20.00"));

            assertThat(trip.getPrice()).isEqualByComparingTo("20.00");
        }

        @Test
        void looksForClashesWithinTheGapAroundTheNewSchedule() { // BR8
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();
            rules = withGap(Duration.ofMinutes(15));
            Instant newStart = START.plus(Duration.ofHours(2));
            Instant newEnd = END.plus(Duration.ofHours(2));
            Duration gap = Duration.ofMinutes(15);
            when(trips.findClashesOfVehicle(trip.getVehicle().getId(), trip.getId(), newStart.minus(gap),
                    newEnd.plus(gap))).thenReturn(List.of(otherTrip("Evening canal")));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(newStart, newEnd, 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("not available");
        }
    }

    private static RulesOfUse withGap(Duration gap) {
        RulesOfUse defaults = RulesOfUse.defaults();
        return new RulesOfUse(defaults.minTripDuration(), defaults.maxTripDuration(), defaults.bookingCutoff(),
                defaults.paymentHold(), defaults.minEnergyLevel(), gap);
    }

    @Nested
    class AssignedVehicleAndDriver {

        @Test
        void refusesAScheduleThatClashesWithAnotherTripOfTheVehicle() {
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();
            Instant newStart = START.plus(Duration.ofHours(2));
            Instant newEnd = END.plus(Duration.ofHours(2));
            when(trips.findClashesOfVehicle(trip.getVehicle().getId(), trip.getId(), newStart, newEnd))
                    .thenReturn(List.of(otherTrip("Morning canal")));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(newStart, newEnd, 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("BUS-01")
                    .hasMessageContaining("not available");
            assertThat(trip.getScheduledStart()).isEqualTo(START);
        }

        @Test
        void refusesAScheduleThatClashesWithAnotherTripOfTheDriver() {
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();
            Instant newStart = START.plus(Duration.ofHours(2));
            Instant newEnd = END.plus(Duration.ofHours(2));
            lenient().when(trips.findClashesOfVehicle(any(), any(), any(), any())).thenReturn(List.of());
            when(trips.findClashesOfDriver(trip.getDriver().getId(), trip.getId(), newStart, newEnd))
                    .thenReturn(List.of(otherTrip("Morning canal")));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(newStart, newEnd, 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Ana Sample")
                    .hasMessageContaining("not available");
            assertThat(trip.getScheduledStart()).isEqualTo(START);
        }

        @Test
        void acceptsAScheduleWhenTheVehicleAndDriverAreFree() {
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();
            Instant newStart = START.plus(Duration.ofHours(2));
            Instant newEnd = END.plus(Duration.ofHours(2));
            when(trips.findClashesOfVehicle(trip.getVehicle().getId(), trip.getId(), newStart, newEnd))
                    .thenReturn(List.of());
            when(trips.findClashesOfDriver(trip.getDriver().getId(), trip.getId(), newStart, newEnd))
                    .thenReturn(List.of());

            CompanyTripResponse changed = service.changeTrip(trip.getId(), request(newStart, newEnd, 20, "15.00"));

            assertThat(changed.scheduledStart()).isEqualTo(newStart);
        }

        @Test
        void aTripWithoutVehicleOrDriverHasNothingToClashWith() {
            loggedInAsOperatorOf(myCompany);

            service.changeTrip(trip.getId(), request(START.plus(Duration.ofHours(2)), END.plus(Duration.ofHours(2)),
                    20, "15.00"));

            verify(trips, never()).findClashesOfVehicle(any(), any(), any(), any());
            verify(trips, never()).findClashesOfDriver(any(), any(), any(), any());
        }
    }

    /**
     * SCRUM-56 AC4, AC5, AC7 checked again (agreed with the PO): a change the assigned vehicle or driver no longer fits
     * is refused, and the trip stays as it was.
     */
    @Nested
    class AssignedVehicleAndDriverStillFit {

        @Test
        void refusesACapacityAboveTheVehiclesSeats() { // AC4
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, END, 21, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The vehicle does not have enough seats: BUS-01 has 20, and the trip takes 21.");
            assertThat(trip.getCapacity()).isEqualTo(20);
        }

        @Test
        void refusesAnotherDepartureHub() { // AC5
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();
            Hub ilhavo = hub(myCompany);
            ilhavo.setName("Ilhavo Hub");
            when(hubs.findById(ilhavo.getId())).thenReturn(Optional.of(ilhavo));
            TripRequest moved = new TripRequest("Ria at sunset", ilhavo.getId(), List.of(CANAL, COSTA_NOVA), START,
                    END, 20, new BigDecimal("15.00"));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), moved))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The vehicle is not at the trip's departure hub: BUS-01 is not kept at Ilhavo Hub.");
            assertThat(trip.getHub()).isSameAs(myHub);
        }

        @Test
        void refusesAnEndAfterTheDriversLicenceExpires() { // AC7
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();
            trip.getDriver().setLicenceExpiry(LocalDate.of(2026, 12, 2));
            Instant nextDay = Instant.parse("2026-12-03T10:00:00Z");

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, nextDay, 20, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("expires on 2026-12-02");
            assertThat(trip.getScheduledEnd()).isEqualTo(END);
        }

        @Test
        void acceptsAChangeTheyStillFit() {
            loggedInAsOperatorOf(myCompany);
            assignVehicleAndDriver();

            CompanyTripResponse changed = service.changeTrip(trip.getId(), request(START, END, 18, "17.50"));

            assertThat(changed.capacity()).isEqualTo(18);
        }
    }

    /** AC10, AC11: only the company's scheduled trips change. */
    @Nested
    class WhichTripsChange {

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = {"IN_PROGRESS", "COMPLETED", "CANCELLED"})
        void refusesATripThatIsNotScheduled(TripState state) {
            loggedInAsOperatorOf(myCompany);
            trip.getStatus().setStatus(state);

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, END, 30, "15.00")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled");
            assertThat(trip.getCapacity()).isEqualTo(20);
        }

        @Test
        void refusesATripOfAnotherCompany() {
            Company otherCompany = withId(new Company());
            loggedInAsOperatorOf(otherCompany);

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, END, 30, "15.00")))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(trip.getCapacity()).isEqualTo(20);
        }

        @Test
        void refusesATripThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(trips.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.changeTrip(missing, request(START, END, 30, "15.00")))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.changeTrip(trip.getId(), request(START, END, 30, "15.00")))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    private TripRequest request(Instant start, Instant end, int capacity, String price) {
        return new TripRequest("Ria at sunset", myHub.getId(), List.of(CANAL, COSTA_NOVA), start, end, capacity,
                new BigDecimal(price));
    }

    /** A vehicle and a driver that fit the trip: 20 seats at its hub, and a licence valid until 2030. */
    private void assignVehicleAndDriver() {
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setCode("BUS-01");
        vehicle.setSeatCapacity(20);
        vehicle.setHub(myHub);
        Driver driver = withId(new Driver());
        driver.setFname("Ana");
        driver.setLname("Sample");
        driver.setLicenceExpiry(LocalDate.of(2030, 12, 31));
        trip.setVehicle(vehicle);
        trip.setDriver(driver);
    }

    private Trip otherTrip(String title) {
        Trip other = trip(myCompany, myHub);
        other.setTitle(title);
        return other;
    }

    private Booking booking(BookingState state, String price) {
        User user = withId(new User());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setTourist(tourist);
        booking.setSeats(2);
        booking.setPrice(new BigDecimal(price));
        booking.setStatus(status);
        return booking;
    }

    private static Trip trip(Company company, Hub hub) {
        TripStatus scheduled = new TripStatus();
        scheduled.setStatus(TripState.SCHEDULED);
        Trip trip = withId(new Trip());
        trip.setTitle("Ria at sunset");
        trip.setCompany(company);
        trip.setHub(hub);
        trip.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        trip.setScheduledStart(START);
        trip.setScheduledEnd(END);
        trip.setCapacity(20);
        trip.setPrice(new BigDecimal("15.00"));
        trip.setStatus(scheduled);
        return trip;
    }

    private static Hub hub(Company company) {
        Hub hub = withId(new Hub());
        hub.setName("Aveiro Hub");
        hub.setCompany(company);
        // Open from 08:00 to 22:00: every trip of these tests fits (SCRUM-70 AC9)
        hub.setOpeningHours(LocalTime.of(8, 0));
        hub.setClosingHours(LocalTime.of(22, 0));
        return hub;
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
